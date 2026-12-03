package io.archsim.benchmarks.report;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The validation page's block of how each latest run's model reaches its knee, and how
 * many of each experiment's counted runs pass each check.
 */
class MechanismBlockTests {

	private static final Map<String, String> SAMPLES = Map.of("java-mixed", "tuned-on", "go-pool", "held-out");

	/** java-mixed's latest run: CPU too high, tail too thin, the model's CPUs binding. */
	private static final JsonNode JAVA_MIXED = JsonText.read("""
			{"cores": {"pass": false, "rates": 5, "worst": {"container": "api-java", "rateRps": 5100,
			  "measured": 1.40, "model": 2.00, "error": 0.43, "within": false}},
			 "shape": {"pass": false, "judged": 3, "shares": [
			  {"share": 0.5, "measuredP95": 2.0, "predictedP95": 2.1, "ratio": 1.05, "within": true},
			  {"share": 0.75, "measuredP95": 3.1, "predictedP95": 2.4, "ratio": 0.77, "within": true},
			  {"share": 0.9, "measuredP95": 10.0, "predictedP95": 2.9, "ratio": 0.29, "within": false}]},
			 "bottleneck": {"pass": false,
			  "measured": {"kneeRps": 5178.2, "container": "api-java", "cores": 1.42, "cpus": 2, "share": 0.71,
			   "cpuBound": false},
			  "predicted": {"kneeRps": 5101.2, "container": "api-java", "cores": 2.0, "cpus": 2, "share": 1.0,
			   "cpuBound": true}}}""");

	/**
	 * go-pool's latest run: every check passes, its knee set by the pool on both sides.
	 */
	private static final JsonNode GO_POOL = JsonText.read("""
			{"cores": {"pass": true, "rates": 5},
			 "shape": {"pass": true, "judged": 2, "shares": []},
			 "bottleneck": {"pass": true,
			  "measured": {"kneeRps": 2030.7, "container": "api-go-pool", "cores": 0.48, "cpus": 2, "share": 0.24,
			   "cpuBound": false},
			  "predicted": {"kneeRps": 2338.3, "container": "postgres", "cores": 0.41, "cpus": 2, "share": 0.205,
			   "cpuBound": false}}}""");

	private static final KeptMechanism KEPT = new KeptMechanism(Map.of("java-mixed", JAVA_MIXED, "go-pool", GO_POOL),
			Map.of("java-mixed", List.of(JAVA_MIXED, JAVA_MIXED, GO_POOL), "go-pool", List.of(GO_POOL)), Set.of());

	private static final List<JsonNode> COMPARISONS = List.of(JsonText.read("{\"experiment\": \"java-mixed\"}"),
			JsonText.read("{\"experiment\": \"go-pool\"}"));

	@Test
	void of_aModelWhoseCpusBindWhereTheStacksDoNot_showsEachSidesShare() {
		String block = MechanismBlock.of(COMPARISONS, SAMPLES, KEPT);

		assertThat(block).contains("| no: Spring Boot service at 71% / 100% |");
	}

	@Test
	void of_aTailTooThinNearTheKnee_namesTheShareAndHowFarOff() {
		String block = MechanismBlock.of(COMPARISONS, SAMPLES, KEPT);

		assertThat(block).contains("| no: at 0.9 of each knee, 0.29 of the measured |");
	}

	@Test
	void of_aRun_showsTheCoresCheckAsTheCalibrationCheckDoes() {
		String block = MechanismBlock.of(COMPARISONS, SAMPLES, KEPT);

		assertThat(block).contains("| [java-mixed](#java-mixed) | tuned on | no: Spring Boot service at 5,100 req/s, "
				+ "2.00 against 1.40 (+43%) |");
	}

	@Test
	void of_eachExperiment_countsItsRunsPassingEachCheck() {
		String block = MechanismBlock.of(COMPARISONS, SAMPLES, KEPT);

		assertThat(block).contains("| 1 of 3, 1 of 3, 1 of 3 |");
	}

	// a different part busiest on each side, both below the line: they agree
	@Test
	void of_twoKneesBelowTheLine_nameEachSidesBusiestPart() {
		String block = MechanismBlock.of(COMPARISONS, SAMPLES, KEPT);

		assertThat(block).contains("| [go-pool](#go-pool) | held out | yes | yes (2 shares) | yes: Go service at 24% / "
				+ "PostgreSQL at 20% | 1 of 1, 1 of 1, 1 of 1 |");
	}

	// kafka's latest run: shown, and marked as no measurement of the stack
	@Test
	void of_aDisturbedLatestRun_saysItIsNotCounted() {
		KeptMechanism disturbed = new KeptMechanism(Map.of("java-mixed", JAVA_MIXED),
				Map.of("java-mixed", List.of(GO_POOL)), Set.of("java-mixed"));

		String block = MechanismBlock.of(List.of(COMPARISONS.get(0)), SAMPLES, disturbed);

		assertThat(block).contains("| 1 of 1, 1 of 1, 1 of 1; the latest run is disturbed and not counted |");
	}

	@Test
	void of_theTable_headsTheBottleneckWithWhatItsCellsShow() {
		String block = MechanismBlock.of(COMPARISONS, SAMPLES, KEPT);

		assertThat(block).contains("| Same container CPU-bound at both knees, or none: the busiest container's share "
				+ "of its CPUs, stack / model |");
	}

	@Test
	void of_aRunWithoutChecks_showsDashes() {
		KeptMechanism none = new KeptMechanism(Map.of(), Map.of(), Set.of());

		String block = MechanismBlock.of(List.of(COMPARISONS.get(0)), SAMPLES, none);

		assertThat(block).contains("| [java-mixed](#java-mixed) | tuned on | - | - | - | - |");
	}

}
