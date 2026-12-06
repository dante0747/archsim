package io.archsim.engine.simulator;

import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import io.archsim.engine.run.RunPreparer;
import io.archsim.engine.simulation.SimulationLimits;
import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.document.ArchitectureDocument;
import io.archsim.model.pricing.PriceSnapshots;
import io.archsim.model.upgrade.UpgradeChange;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A run of a design given at an older schema keeps what upgrading it changed (ADR-0139):
 * the run prepared from it holds the notes, and its report's model notes end with them. A
 * design at the current schema has none.
 */
class UpgradedRunTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final String RAISED = "api.scaleIntervalS: 0.05 s raised to 0.1 s by the upgrade to schema 1.12,"
			+ " the shortest interval a periodic loop may have.";

	private final Simulator simulator = new Simulator(StandardComponents.registry(), PriceSnapshots.shipped());

	@Test
	void prepare_aDesignSavedBeforeOnePointTwelve_holdsWhatItsUpgradeChanged() {
		RunPreparer preparer = new RunPreparer(StandardComponents.registry(), PriceSnapshots.shipped());

		List<UpgradeChange> upgrades = preparer.prepare(design("1.11", "0.05"), null, SimulationLimits.DEFAULT, null)
			.upgrades();

		assertThat(upgrades).extracting(UpgradeChange::message).containsExactly(RAISED);
	}

	@Test
	void run_aDesignSavedBeforeOnePointTwelve_endsItsModelNotesWithWhatItsUpgradeChanged() {
		JsonNode notes = this.simulator.run(design("1.11", "0.05"), RunRequest.of(null)).at("/assumptions/modelNotes");

		assertThat(notes.get(notes.size() - 1).stringValue()).isEqualTo(RAISED);
	}

	@Test
	void run_aCurrentDesign_hasNoNoteOfAnUpgrade() {
		JsonNode current = design(ArchitectureDocument.SCHEMA_VERSION, "0.1");

		JsonNode notes = this.simulator.run(current, RunRequest.of(null)).at("/assumptions/modelNotes");

		assertThat(notes.valueStream().map(JsonNode::stringValue)).noneMatch((note) -> note.contains("the upgrade"));
	}

	@Test
	void run_aDesignStoredUpgradedWithWhatTheUpgradeChanged_endsItsModelNotesWithIt() {
		// a queued run's design is stored upgraded, its changes beside it
		UpgradeChange raised = new UpgradeChange("api", null, "scaleIntervalS", RAISED);
		JsonNode stored = design(ArchitectureDocument.SCHEMA_VERSION, "0.1");

		JsonNode notes = this.simulator.run(stored, RunRequest.of(null).withUpgrades(List.of(raised)))
			.at("/assumptions/modelNotes");

		assertThat(notes.get(notes.size() - 1).stringValue()).isEqualTo(RAISED);
	}

	@Test
	void run_aQuickCheckAnsweredFromItsSample_endsItsModelNotesWithWhatItsUpgradeChanged() {
		JsonNode report = this.simulator.run(steady("1.10"), RunRequest.of(null).withMode(SimulationMode.SAMPLED));
		JsonNode notes = report.at("/assumptions/modelNotes");

		assertThat(report.at("/simulationMode/kind").stringValue()).isEqualTo("sampled");
		assertThat(notes.get(notes.size() - 1).stringValue()).startsWith("siblingSpeed: set to 1 for the design");
	}

	/**
	 * Clients calling a service at a steady load for ten minutes, long enough for a quick
	 * check to answer from a sample.
	 * @param version the design's schema version
	 */
	private static JsonNode steady(String version) {
		return JSON.readTree("""
				{"schemaVersion": "%s", "kind": "archsim.architecture", "metadata": {"name": "steady"},
				 "architecture": {"nodes": [{"id": "clients", "type": "traffic_source"},
				    {"id": "api", "type": "service", "config": {"replicas": 1, "workersPerReplica": 32,
				      "cpuCores": 4, "serviceTimeMs": {"kind": "constant", "value": 10}}}],
				  "edges": [{"id": "clients-api", "source": "clients", "target": "api"}]},
				 "workload": {"rps": 230, "durationS": 600, "warmupS": 2, "arrivalProcess": "deterministic"}}"""
			.formatted(version));
	}

	/**
	 * Clients calling a service that autoscales.
	 * @param version the design's schema version
	 * @param scaleIntervalS how often its autoscaler evaluates, in seconds, as JSON
	 */
	private static JsonNode design(String version, String scaleIntervalS) {
		return JSON.readTree("""
				{"schemaVersion": "%s", "kind": "archsim.architecture", "metadata": {"name": "upgraded"},
				 "architecture": {"siblingSpeed": 1, "nodes": [{"id": "clients", "type": "traffic_source"},
				    {"id": "api", "type": "service", "config": {"autoscaling": true, "scaleIntervalS": %s,
				      "serviceTimeMs": {"kind": "constant", "value": 10}}}],
				  "edges": [{"id": "clients-api", "source": "clients", "target": "api"}]},
				 "workload": {"rps": 50, "durationS": 5, "warmupS": 1}}""".formatted(version, scaleIntervalS));
	}

}
