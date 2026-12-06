package io.archsim.app.runs;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import io.archsim.engine.version.EngineVersions;
import io.archsim.model.upgrade.UpgradeChange;

/**
 * The {@code simulation_runs} table, with the designs its runs simulate in
 * {@code run_designs}: each run is a row and its own job, and each design is stored once,
 * under its digest, however many runs simulate it. The API queues runs, asks for them to
 * stop and prunes the runs a project no longer keeps; the workers claim them, record
 * their progress and outcome. Whatever deletes runs, here or with their project or
 * workspace, the schema deletes with them the designs no run refers to any more (V4's
 * trigger, ADR-0110).
 */
@Repository
class RunRepository {

	private static final String COLUMNS = """
			id, project_id, workspace_id, label, scenario_id, scenario_name, status, progress, error, seed,
			engine_version, input_digest, result_digest, summary, wall_seconds, created_at, started_at, finished_at,
			group_id, seed_index, mode""";

	/**
	 * Stores a run, what upgrading its design changed, and its design in one statement. A
	 * new design is stored under the digest of its JSON as PostgreSQL writes
	 * {@code jsonb} out, as V4 computed it for the designs it moved. A stored one is
	 * updated to itself instead, which locks its row until the transaction ends: under
	 * READ COMMITTED, the deletion of the design's last other run waits for this run,
	 * then keeps the design for it (V4's trigger). So any statement that makes a run
	 * refer to a design stores the design this way: one that only copied a digest would
	 * lock the design only in its foreign-key check, after its row is written, and would
	 * then fail on the foreign key where this stores the design again.
	 */
	private static final String QUEUE_WITH_DESIGN = """
			WITH design AS (
			    INSERT INTO run_designs (digest, document)
			    SELECT encode(sha256(convert_to(document::text, 'UTF8')), 'hex'), document
			    FROM (SELECT CAST(:document AS jsonb) AS document) AS given
			    ON CONFLICT (digest) DO UPDATE SET digest = EXCLUDED.digest
			    RETURNING digest)
			INSERT INTO simulation_runs (id, project_id, workspace_id, created_by, label, scenario_id,
			    scenario_name, status, progress, seed, engine_version, design_digest, max_requests,
			    max_wall_seconds, mode, group_id, seed_index, attempts, created_at, upgrades)
			VALUES (:id, :project, :workspace, :createdBy, :label, :scenarioId, :scenarioName, 'queued', 0,
			    :seed, :engine, (SELECT digest FROM design), :maxRequests, :maxWallSeconds, :mode, :group,
			    :index, 0, :now, CAST(:upgrades AS jsonb))""";

	/** Runs, each with the design it simulates. */
	private static final String RUNS_WITH_DESIGNS = """
			simulation_runs AS run JOIN run_designs AS design ON design.digest = run.design_digest""";

	/**
	 * Deletes, oldest first, a project's runs older than its newest {@code :keep} (in the
	 * order its list shows them) whose unit, the run itself or its seed group, has no run
	 * it keeps: one among its newest, one a worker has yet to finish, or one a review
	 * refers to. The review's tables are read here, in the statement that deletes, as the
	 * reviews build on runs and cannot be asked, and so that a sign-off or comment
	 * already written is seen.
	 */
	private static final String PRUNE_PAST_LIMIT = """
			WITH oldest_kept AS (
			    SELECT created_at, id FROM simulation_runs WHERE project_id = :project
			    ORDER BY created_at DESC, id DESC OFFSET :keep - 1 LIMIT 1)
			DELETE FROM simulation_runs WHERE id IN (
			    SELECT run.id FROM simulation_runs run
			    WHERE run.project_id = :project
			      AND (run.created_at, run.id) < (SELECT created_at, id FROM oldest_kept)
			      AND NOT EXISTS (
			          SELECT 1 FROM simulation_runs kept
			          WHERE (kept.id = run.id OR kept.group_id = run.group_id)
			            AND ((kept.created_at, kept.id) >= (SELECT created_at, id FROM oldest_kept)
			                 OR kept.status IN ('queued', 'running')
			                 OR EXISTS (SELECT 1 FROM review_signoffs WHERE review_signoffs.run_id = kept.id)
			                 OR EXISTS (SELECT 1 FROM comments WHERE comments.run_id = kept.id)))
			    ORDER BY run.created_at, run.id
			    LIMIT :limit
			    FOR UPDATE OF run SKIP LOCKED)""";

	private final JdbcClient jdbc;

	private final JsonMapper json;

	RunRepository(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	/**
	 * Queues a run: any worker may claim it from now on. Its design is stored with it,
	 * unless a run of the same design stored it already.
	 * @param queued the run, who starts it and when
	 */
	void add(QueuedRun queued) {
		NewRun run = queued.run();
		GroupPlace group = queued.group();
		this.jdbc.sql(QUEUE_WITH_DESIGN)
			.param("id", queued.id())
			.param("project", run.destination().projectId())
			.param("workspace", run.destination().workspaceId())
			.param("createdBy", queued.createdBy())
			.param("label", run.label())
			.param("scenarioId", run.prepared().scenarioId())
			.param("scenarioName", run.prepared().scenarioName())
			.param("seed", run.prepared().seed())
			.param("engine", EngineVersions.ENGINE)
			.param("document", this.json.writeValueAsString(run.prepared().document()))
			.param("maxRequests", run.destination().limits().maxRequests())
			.param("maxWallSeconds", run.destination().limits().maxWallSeconds())
			.param("mode", run.mode().json())
			.param("group", (group != null) ? group.groupId() : null)
			.param("index", (group != null) ? group.index() : null)
			.param("now", Timestamp.from(queued.queuedAt()))
			.param("upgrades", upgrades(run.prepared().upgrades()))
			.update();
	}

	// what upgrading the run's design changed, as JSON; none when it changed nothing
	private @Nullable String upgrades(List<UpgradeChange> changes) {
		return changes.isEmpty() ? null : this.json.writeValueAsString(UpgradeChange.toJson(changes));
	}

	Optional<StoredRun> find(String id) {
		return this.jdbc.sql("SELECT " + COLUMNS + " FROM simulation_runs WHERE id = :id")
			.param("id", id)
			.query((rows, number) -> stored(rows))
			.optional();
	}

	/**
	 * A project's latest runs.
	 * @param projectId the project
	 * @param limit how many at most
	 * @return the runs, newest first; runs stored at the same instant (by two of the
	 * API's servers) by id, so the list keeps its order
	 */
	List<RunView> ofProject(String projectId, int limit) {
		return this.jdbc
			.sql("SELECT " + COLUMNS + " FROM simulation_runs WHERE project_id = :project "
					+ "ORDER BY created_at DESC, id DESC LIMIT :limit")
			.param("project", projectId)
			.param("limit", limit)
			.query((rows, number) -> stored(rows).view())
			.list();
	}

	/**
	 * A run's report, read.
	 * @param id the run
	 * @return the report, if the run has one
	 */
	Optional<JsonNode> reportDocument(String id) {
		return report(id).map(this.json::readTree);
	}

	/**
	 * A run's report, as stored.
	 * @param id the run
	 * @return the report's JSON, if the run has one
	 */
	Optional<String> report(String id) {
		return this.jdbc.sql("SELECT report::text FROM simulation_runs WHERE id = :id AND report IS NOT NULL")
			.param("id", id)
			.query(String.class)
			.optional();
	}

	/**
	 * The design a run simulates, as stored.
	 * @param id the run
	 * @return the design's JSON
	 */
	String input(String id) {
		return this.jdbc.sql("SELECT design.document::text FROM " + RUNS_WITH_DESIGNS + " WHERE run.id = :id")
			.param("id", id)
			.query(String.class)
			.single();
	}

	/**
	 * Asks for a run to stop: a queued run is cancelled now; a running one is marked, and
	 * its worker stops it after its next renewal.
	 * @param id the run
	 * @param now the time
	 */
	void requestCancel(String id, Instant now) {
		Timestamp at = Timestamp.from(now);
		int cancelled = this.jdbc
			.sql("UPDATE simulation_runs SET status = 'cancelled', finished_at = :now, cancel_requested_at = :now "
					+ "WHERE id = :id AND status = 'queued'")
			.param("now", at)
			.param("id", id)
			.update();
		if (cancelled == 0) {
			this.jdbc
				.sql("UPDATE simulation_runs SET cancel_requested_at = COALESCE(cancel_requested_at, :now) "
						+ "WHERE id = :id AND status = 'running'")
				.param("now", at)
				.param("id", id)
				.update();
		}
	}

	/**
	 * The design a run simulates, read.
	 * @param id the run
	 * @return the design
	 */
	JsonNode inputDocument(String id) {
		return this.json.readTree(input(id));
	}

	/**
	 * Deletes a run, and with it its design when no other run simulates it (V4's
	 * trigger).
	 * @param id the run
	 */
	void delete(String id) {
		this.jdbc.sql("DELETE FROM simulation_runs WHERE id = :id").param("id", id).update();
	}

	/**
	 * The projects with more runs than they keep.
	 * @param kept the runs a project keeps
	 * @return their ids
	 */
	List<String> projectsWithMoreRunsThan(int kept) {
		return this.jdbc.sql("SELECT project_id FROM simulation_runs GROUP BY project_id HAVING count(*) > :kept")
			.param("kept", kept)
			.query((rows, number) -> rows.getString("project_id"))
			.list();
	}

	/**
	 * Deletes some of a project's runs past its newest, oldest first: those it no longer
	 * needs ({@link RunRetention} says which), and with them the designs no other run
	 * simulates (V4's trigger). Runs another transaction holds, as another instance's
	 * prune does, are left to it; the designs of the runs it deletes are not, so it waits
	 * for one that another transaction queueing or deleting runs of it holds, until that
	 * transaction ends.
	 * @param projectId the project
	 * @param kept how many runs it keeps
	 * @param limit how many runs to delete at most
	 * @return how many it deleted
	 */
	int prunePastLimit(String projectId, int kept, int limit) {
		return this.jdbc.sql(PRUNE_PAST_LIMIT)
			.param("project", projectId)
			.param("keep", kept)
			.param("limit", limit)
			.update();
	}

	/**
	 * The runs of a seed group.
	 * @param groupId the group
	 * @return its runs, in seed order
	 */
	List<RunView> ofGroup(String groupId) {
		return this.jdbc
			.sql("SELECT " + COLUMNS + " FROM simulation_runs WHERE group_id = :group "
					+ "ORDER BY seed_index, created_at")
			.param("group", groupId)
			.query((rows, number) -> stored(rows).view())
			.list();
	}

	/**
	 * The objectives of the design a run simulates.
	 * @param id the run
	 * @return the objectives, or none
	 */
	Optional<JsonNode> objectives(String id) {
		return this.jdbc
			.sql("SELECT (design.document -> 'objectives')::text FROM " + RUNS_WITH_DESIGNS + " WHERE run.id = :id "
					+ "AND jsonb_typeof(design.document -> 'objectives') = 'object'")
			.param("id", id)
			.query(String.class)
			.optional()
			.map(this.json::readTree);
	}

	private StoredRun stored(ResultSet rows) throws SQLException {
		RunView view = new RunView(rows.getString("id"), rows.getString("project_id"), rows.getString("label"),
				rows.getString("scenario_id"), rows.getString("scenario_name"), rows.getString("status"),
				rows.getDouble("progress"), json(rows.getString("error")), rows.getLong("seed"),
				rows.getString("engine_version"), rows.getString("input_digest"), rows.getString("result_digest"),
				json(rows.getString("summary")), rows.getObject("wall_seconds", Double.class),
				rows.getTimestamp("created_at").toInstant(), instant(rows.getTimestamp("started_at")),
				instant(rows.getTimestamp("finished_at")), null, rows.getString("group_id"),
				rows.getObject("seed_index", Integer.class), rows.getString("mode"));
		return new StoredRun(rows.getString("workspace_id"), view);
	}

	private @Nullable JsonNode json(@Nullable String text) {
		return (text != null) ? this.json.readTree(text) : null;
	}

	private static @Nullable Instant instant(@Nullable Timestamp time) {
		return (time != null) ? time.toInstant() : null;
	}

}
