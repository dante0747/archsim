package io.archsim.benchmarks.judgement;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The kept runs both engine labels re-simulated, paired by experiment and calibration
 * time, the disturbed ones left out.
 */
class PairedRunsTests {

	@Test
	void of_twoLabels_pairsTheRunsBothChecked() {
		Map<String, Map<String, JsonNode>> before = Map.of("pg-mixed",
				Map.of("2026-11-01T00:00:00Z", Checks.knee(0.10), "2026-11-02T00:00:00Z", Checks.knee(0.20)));
		Map<String, Map<String, JsonNode>> after = Map.of("pg-mixed",
				Map.of("2026-11-02T00:00:00Z", Checks.knee(0.05)));

		PairedRuns.Pairing pairing = PairedRuns.of(before, after);

		assertThat(pairing.runs()).singleElement()
			.satisfies((run) -> assertThat(run.calibratedAt()).isEqualTo("2026-11-02T00:00:00Z"));
		assertThat(pairing.unpaired()).isEqualTo(1);
	}

	// a run that missed the objective below a load where it met it measured no limit
	@Test
	void of_aDisturbedRun_isLeftOut() {
		Map<String, Map<String, JsonNode>> before = Map.of("pg-mixed",
				Map.of("2026-11-01T00:00:00Z", Checks.disturbed(0.10), "2026-11-02T00:00:00Z", Checks.knee(0.20)));

		PairedRuns.Pairing pairing = PairedRuns.of(before, before);

		assertThat(pairing.runs()).extracting(PairedRun::calibratedAt).containsExactly("2026-11-02T00:00:00Z");
		assertThat(pairing.disturbed()).isEqualTo(1);
	}

	@Test
	void of_runsOfSeveralExperiments_areInTheirOrderThenByTime() {
		Map<String, Map<String, JsonNode>> both = Map.of("pg-mixed", Map.of("2026-11-02T00:00:00Z", Checks.knee(0.1)),
				"cache-aside",
				Map.of("2026-11-03T00:00:00Z", Checks.knee(0.1), "2026-11-01T00:00:00Z", Checks.knee(0.1)));

		List<PairedRun> runs = PairedRuns.of(both, both).runs();

		assertThat(runs).extracting(PairedRun::experiment).containsExactly("cache-aside", "cache-aside", "pg-mixed");
		assertThat(runs.get(0).calibratedAt()).isEqualTo("2026-11-01T00:00:00Z");
	}

}
