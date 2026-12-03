package io.archsim.benchmarks.consistency;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A check file in one line of the log.
 */
class CheckSummaryTests {

	@Test
	void of_aConsistentModel_saysSo() {
		JsonNode file = JsonText.read("{\"checks\": {\"objective\": {\"pass\": true}, \"consistent\": true}}");

		assertThat(CheckSummary.of(file)).isEqualTo("consistent with its calibration");
	}

	// the page gives the figures; the log names what the model contradicts
	@Test
	void of_aModelWithoutRoomForTheNetwork_namesTheRate() {
		JsonNode file = JsonText.read("""
				{"checks": {"objective": {"pass": true, "judgedAt": [50, 2182.0], "missedAt": []},
				 "clientNetwork": {"pass": false, "rateRps": 2182.0, "excess": 694.28},
				 "cores": null, "consistent": false}}""");

		assertThat(CheckSummary.of(file))
			.isEqualTo("not consistent with its calibration: leaves no room for the client network at 2,182 req/s");
	}

	// a stack that met the objective at no calibrated rate judges no objective: the line
	// names only the check that failed
	@Test
	void of_anObjectiveNotJudged_isNotAContradiction() {
		JsonNode file = JsonText.read("""
				{"checks": {"objective": null,
				 "clientNetwork": {"pass": false, "rateRps": 2182.0, "excess": 694.28},
				 "cores": null, "consistent": false}}""");

		assertThat(CheckSummary.of(file))
			.isEqualTo("not consistent with its calibration: leaves no room for the client network at 2,182 req/s");
	}

	@Test
	void of_aModelP95OutsideTheTolerance_namesTheRate() {
		JsonNode file = JsonText.read("""
				{"checks": {"objective": null, "clientNetwork": null, "cores": null,
				 "p95": {"pass": false, "worst": {"rateRps": 2875.0, "ratio": 0.23}},
				 "consistent": false}}""");

		assertThat(CheckSummary.of(file))
			.isEqualTo("not consistent with its calibration: p95 outside criterion 2's tolerance at 2,875 req/s");
	}

	@Test
	void of_aCalibrationWhereNoCheckCanBeMade_saysSo() {
		JsonNode file = JsonText.read(
				"{\"checks\": {\"objective\": null, \"clientNetwork\": null, \"cores\": null, \"consistent\": null}}");

		assertThat(CheckSummary.of(file)).isEqualTo("no check can be made of its calibration");
	}

}
