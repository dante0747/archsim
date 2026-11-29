package io.archsim.model.upgrade;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.DesignDocuments;
import io.archsim.model.document.ArchitectureDocument;
import io.archsim.model.issue.Issue;
import io.archsim.model.validation.DocumentValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * The upgrade to schema 1.12 (ADR-0121): a periodic loop's interval above 0 and under a
 * tenth of a second, in a part's settings or a scenario's override of them, is raised to
 * a tenth; an interval 1.11 refused, one written as text, any other setting and a current
 * design are left as written.
 */
class RaiseIntervalFloorsTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Test
	void toCurrent_aDesignBeforeOnePointTwelveWithIntervalsUnderATenthOfASecond_raisesThemToATenth() {
		ObjectNode upgraded = Upgrades.toCurrent(periodic("1.11", new Intervals(0.05, 0.01, 1e-9, 0.075))).document();

		assertThat(upgraded)
			.isEqualTo(periodic(ArchitectureDocument.SCHEMA_VERSION, new Intervals(0.1, 0.1, 0.1, 0.1)));
	}

	@Test
	void toCurrent_aDesignBeforeOnePointTwelveWithIntervalsOfATenthOfASecondOrMore_keepsThem() {
		Intervals seconds = new Intervals(0.5, 0.1, 60.0, 15);

		ObjectNode upgraded = Upgrades.toCurrent(periodic("1.11", seconds)).document();

		assertThat(upgraded).isEqualTo(periodic(ArchitectureDocument.SCHEMA_VERSION, seconds));
	}

	@Test
	void toCurrent_aDesignBeforeOnePointTwelveWithIntervalsOfZeroOrLess_leavesThemAsWritten() {
		// 1.11 refused them, and the upgrade does not make them valid
		Intervals seconds = new Intervals(0, -15, 0, -1);

		ObjectNode upgraded = Upgrades.toCurrent(periodic("1.11", seconds)).document();

		assertThat(upgraded).isEqualTo(periodic(ArchitectureDocument.SCHEMA_VERSION, seconds));
	}

	@Test
	void load_aOnePointElevenDesignWithAnIntervalOfZero_isStillRefused() {
		ArchitectureDocument upgraded = DesignDocuments.load(periodic("1.11", new Intervals(0, 15, 60, 15)));

		assertThat(DocumentValidator.standard().validate(upgraded).errors()).extracting(Issue::code, Issue::nodeId)
			.contains(tuple("node.config_invalid", "api"));
	}

	@Test
	void toCurrent_aDesignBeforeOnePointTwelveWithAnIntervalWrittenAsText_leavesItAsWritten() {
		ObjectNode written = (ObjectNode) JSON.readTree("""
				{"schemaVersion": "1.11", "architecture": {"nodes": [
				 {"id": "api", "type": "service", "config": {"autoscaling": true, "scaleIntervalS": "0.05"}}],
				 "edges": []}}""");

		JsonNode interval = Upgrades.toCurrent(written).document().at("/architecture/nodes/0/config/scaleIntervalS");

		assertThat(interval).isEqualTo(JSON.readTree("\"0.05\""));
	}

	@Test
	void toCurrent_aDesignBeforeOnePointTwelve_keepsItsOtherSettingsUnderATenth() {
		// only a part's interval is raised, not its share of CPU nor an interval that an
		// override of a link names
		ObjectNode design = (ObjectNode) JSON.readTree("""
				{"schemaVersion": "1.11", "architecture": {"nodes": [
				 {"id": "api", "type": "service", "config": {"cpuShare": 0.05}}], "edges": []},
				 "scenarios": [{"id": "lean", "name": "Lean", "overrides": [
				  {"target": {"kind": "node", "id": "api"}, "path": "cpuShare", "value": 0.05},
				  {"target": {"kind": "edge", "id": "api-db"}, "path": "scaleIntervalS", "value": 0.05}]}]}""");

		ObjectNode upgraded = Upgrades.toCurrent(design).document();

		assertThat(upgraded.at("/architecture/nodes/0/config")).isEqualTo(design.at("/architecture/nodes/0/config"));
		assertThat(upgraded.at("/scenarios")).isEqualTo(design.at("/scenarios"));
	}

	@Test
	void toCurrent_aCurrentDesign_keepsItsIntervalsAsTheyAre() {
		// a current design with an interval under its floor is refused when it is read,
		// not raised: the upgrade leaves the current schema alone
		ObjectNode current = periodic(ArchitectureDocument.SCHEMA_VERSION, new Intervals(0.05, 0.01, 1e-9, 0.075));

		assertThat(Upgrades.toCurrent(current).document()).isEqualTo(current);
	}

	/**
	 * A design whose service scales, whose cluster scans and whose cache snapshots on
	 * intervals, with a scenario that sets the service's.
	 * @param version its schema version
	 * @param seconds its intervals
	 */
	private static ObjectNode periodic(String version, Intervals seconds) {
		return (ObjectNode) JSON.readTree("""
				{"schemaVersion": "%s", "kind": "archsim.architecture", "metadata": {"name": "periodic"},
				 "architecture": {"siblingSpeed": 1, "nodes": [
				 {"id": "api", "type": "service", "config": {"autoscaling": true, "scaleIntervalS": %s}},
				 {"id": "pool", "type": "kubernetes_cluster",
				  "config": {"clusterAutoscaler": true, "scanIntervalS": %s}},
				 {"id": "cache", "type": "cache", "config": {"persistence": "rdb", "snapshotIntervalS": %s}}],
				 "edges": []},
				 "workload": {"rps": 5},
				 "scenarios": [{"id": "eager", "name": "Eager", "overrides": [
				  {"target": {"kind": "node", "id": "api"}, "path": "scaleIntervalS", "value": %s}]}]}"""
			.formatted(version, seconds.scale(), seconds.scan(), seconds.snapshot(), seconds.scenario()));
	}

	/**
	 * A periodic design's intervals, in seconds.
	 *
	 * @param scale its service's evaluation interval
	 * @param scan its cluster's scan interval
	 * @param snapshot its cache's snapshot interval
	 * @param scenario the service's evaluation interval its scenario sets
	 */
	private record Intervals(Number scale, Number scan, Number snapshot, Number scenario) {
	}

}
