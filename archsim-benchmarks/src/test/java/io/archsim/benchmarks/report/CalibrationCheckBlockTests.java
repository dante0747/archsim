package io.archsim.benchmarks.report;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The validation page's block on each latest run's model against its own calibration
 * (ADR-0125): its four checks, and whether it is consistent with the passes it was
 * derived from.
 */
class CalibrationCheckBlockTests {

	private static final Map<String, String> SAMPLES = Map.of("java-mixed", "tuned-on", "python-wide", "held-out",
			"chain", "tuned-on");

	/** java-mixed's latest check: no room for the client network, the rest within. */
	private static final JsonNode JAVA_MIXED_CHECK = JsonText.read("""
			{"experiment": "java-mixed", "engineVersion": "1.6.4",
			 "rates": [{"rateRps": 50}, {"rateRps": 588.0}, {"rateRps": 2933.0}, {"rateRps": 3631.0}],
			 "checks": {"objective": {"pass": true, "judgedAt": [50, 588.0, 2933.0, 3631.0], "missedAt": []},
			  "clientNetwork": {"pass": false, "rateRps": 3631.0, "measuredP50": 0.479,
			   "modelP50WithoutClientLatency": 0.5274, "excess": 0.101},
			  "p95": {"pass": true, "worst": {"rateRps": 50, "measured": 4.65, "model": 3.44, "ratio": 0.74,
			   "within": true}},
			  "cores": {"pass": true, "rates": 4, "worst": {"container": "api-java", "rateRps": 3631.0,
			   "measured": 0.94, "model": 1.05, "error": 0.117, "within": true}},
			  "consistent": false}}""");

	/**
	 * python-wide's: saturated at its top pass, where its stack missed the objective too,
	 * and PostgreSQL's CPU outside the tolerance.
	 */
	private static final JsonNode PYTHON_WIDE_CHECK = JsonText.read("""
			{"experiment": "python-wide", "engineVersion": "1.6.4",
			 "rates": [{"rateRps": 50}, {"rateRps": 1183.0}, {"rateRps": 2182.0}],
			 "checks": {"objective": {"pass": true, "judgedAt": [50, 1183.0], "missedAt": []},
			  "clientNetwork": {"pass": false, "rateRps": 2182.0, "measuredP50": 2.1304,
			   "modelP50WithoutClientLatency": 1481.2325, "excess": 694.28},
			  "p95": {"pass": true, "worst": {"rateRps": 50, "measured": 3.59, "model": 6.65, "ratio": 1.85,
			   "within": true}},
			  "cores": {"pass": false, "rates": 3, "worst": {"container": "postgres", "rateRps": 2182.0,
			   "measured": 0.388, "model": 0.7224, "error": 0.8619, "within": false}},
			  "consistent": false}}""");

	/** chain's: its model's p95 at the top pass a quarter of the measured one. */
	private static final JsonNode CHAIN_CHECK = JsonText.read("""
			{"experiment": "chain", "engineVersion": "1.6.4",
			 "rates": [{"rateRps": 50}, {"rateRps": 2875.0}],
			 "checks": {"objective": {"pass": true, "judgedAt": [50, 2875.0], "missedAt": []},
			  "clientNetwork": {"pass": false, "rateRps": 2875.0, "measuredP50": 0.89,
			   "modelP50WithoutClientLatency": 1.31, "excess": 0.47},
			  "p95": {"pass": false, "worst": {"rateRps": 2875.0, "measured": 6.1, "model": 1.4, "ratio": 0.23,
			   "within": false}},
			  "cores": null, "consistent": false}}""");

	/** A run without an anchor whose model misses the objective at its top rate. */
	private static final JsonNode MISSED_CHECK = JsonText.read("""
			{"experiment": "java-mixed", "engineVersion": "1.6.4",
			 "rates": [{"rateRps": 50}, {"rateRps": 2182.0}],
			 "checks": {"objective": {"pass": false, "judgedAt": [50, 2182.0], "missedAt": [2182.0]},
			  "clientNetwork": null, "p95": null, "cores": null, "consistent": false}}""");

	private static final JsonNode JAVA_MIXED = JsonText.read("{\"experiment\": \"java-mixed\"}");

	@Test
	void of_aRunWithoutRoomForTheNetwork_showsBothMediansAndTheExcess() {
		String block = CalibrationCheckBlock.of(List.of(JAVA_MIXED), SAMPLES, Map.of("java-mixed", JAVA_MIXED_CHECK));

		assertThat(block).contains("| [java-mixed](#java-mixed) | tuned on | 3,631 | 0.48 / 0.53 ms (+10%) | no | yes "
				+ "(4 of 4 rates) | yes | yes | no |");
	}

	// the stack itself missed the objective at its top pass: that rate is not judged
	@Test
	void of_aModelManyTimesTheStack_saysHowManyTimesAndCountsTheRatesJudged() {
		JsonNode comparison = JsonText.read("{\"experiment\": \"python-wide\"}");

		String block = CalibrationCheckBlock.of(List.of(comparison), SAMPLES, Map.of("python-wide", PYTHON_WIDE_CHECK));

		assertThat(block)
			.contains("| [python-wide](#python-wide) | held out | 2,182 | 2.13 / 1,481 ms (695 times) | no "
					+ "| yes (2 of 3 rates) | yes | no: PostgreSQL at 2,182 req/s, 0.72 against 0.39 (+86%) | no |");
	}

	@Test
	void of_aModelP95OutsideTheTolerance_namesTheRateAndTheRatio() {
		JsonNode comparison = JsonText.read("{\"experiment\": \"chain\"}");

		String block = CalibrationCheckBlock.of(List.of(comparison), SAMPLES, Map.of("chain", CHAIN_CHECK));

		assertThat(block).contains("| no: 2,875 req/s, 0.23 of the measured | - | no |");
	}

	@Test
	void of_aModelP95AboveTheTolerance_saysHowManyTimesTheMeasuredItIs() {
		JsonNode comparison = JsonText.read("{\"experiment\": \"chain\"}");
		JsonNode check = JsonText.read("""
				{"experiment": "chain", "engineVersion": "1.6.4", "rates": [{"rateRps": 50}, {"rateRps": 2875.0}],
				 "checks": {"objective": null, "clientNetwork": null,
				  "p95": {"pass": false, "worst": {"rateRps": 2875.0, "measured": 6.1, "model": 27.45, "ratio": 4.5,
				   "within": false}},
				  "cores": null, "consistent": false}}""");

		String block = CalibrationCheckBlock.of(List.of(comparison), SAMPLES, Map.of("chain", check));

		assertThat(block).contains("| no: 2,875 req/s, 4.50 times the measured | - | no |");
	}

	@Test
	void of_aModelMissingTheObjective_listsWhereItMissed() {
		String block = CalibrationCheckBlock.of(List.of(JAVA_MIXED), SAMPLES, Map.of("java-mixed", MISSED_CHECK));

		assertThat(block).contains("| no: missed at 2,182 req/s |");
	}

	// without an anchor the top pass is the staircase's highest rate, and the medians and
	// the room are not judged
	@Test
	void of_aRunWithoutAnAnchor_showsTheTopRateAndDashes() {
		String block = CalibrationCheckBlock.of(List.of(JAVA_MIXED), SAMPLES, Map.of("java-mixed", MISSED_CHECK));

		assertThat(block).contains(
				"| [java-mixed](#java-mixed) | tuned on | 2,182 | - | - | no: missed at 2,182 req/s | - | - | no |");
	}

	@Test
	void of_aRunWhereNoCheckCanBeMade_showsADashForItsConsistency() {
		JsonNode unjudged = JsonText.read("""
				{"experiment": "java-mixed", "engineVersion": "1.6.4", "rates": [{"rateRps": 50}],
				 "checks": {"objective": null, "clientNetwork": null, "p95": null, "cores": null,
				  "consistent": null}}""");

		String block = CalibrationCheckBlock.of(List.of(JAVA_MIXED), SAMPLES, Map.of("java-mixed", unjudged));

		assertThat(block).contains("| [java-mixed](#java-mixed) | tuned on | 50 | - | - | - | - | - | - |");
	}

	@Test
	void of_aRunWithoutACheck_saysItIsNotChecked() {
		String block = CalibrationCheckBlock.of(List.of(JAVA_MIXED), SAMPLES, Map.of());

		assertThat(block).contains("| [java-mixed](#java-mixed) | tuned on | - | - | - | - | - | - | not checked |");
	}

	@Test
	void of_theChecks_nameTheEngineThatMadeThem() {
		String block = CalibrationCheckBlock.of(List.of(JAVA_MIXED), SAMPLES, Map.of("java-mixed", JAVA_MIXED_CHECK));

		assertThat(block).contains("simulated again by engine 1.6.4");
	}

}
