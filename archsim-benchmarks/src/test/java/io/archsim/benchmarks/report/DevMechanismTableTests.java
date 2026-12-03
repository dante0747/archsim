package io.archsim.benchmarks.report;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The development page's table of how each engine's counted runs reach their knee: for
 * each check, how many of the runs that could make it pass.
 */
class DevMechanismTableTests {

	private static final JsonNode CORES_ONLY = JsonText
		.read("{\"cores\": {\"pass\": true}, \"shape\": {\"pass\": false}, \"bottleneck\": null}");

	private static final JsonNode BOTTLENECK_ONLY = JsonText
		.read("{\"cores\": {\"pass\": false}, \"shape\": {\"pass\": false}, \"bottleneck\": {\"pass\": true}}");

	@Test
	void lines_anEngine_countsItsRunsPassingEachCheckOfThoseThatMadeIt() {
		List<String> lines = DevMechanismTable.lines(List.of("1.6.0"),
				Map.of("1.6.0", List.of(CORES_ONLY, BOTTLENECK_ONLY)));

		assertThat(lines).contains("| 1.6.0 | 1 of 2 | 0 of 2 | 1 of 1 |");
	}

	@Test
	void lines_engines_keepTheirOrder() {
		List<String> lines = DevMechanismTable.lines(List.of("1.6.0", "0.16.0"),
				Map.of("1.6.0", List.of(CORES_ONLY), "0.16.0", List.of(BOTTLENECK_ONLY)));

		assertThat(lines).containsSubsequence("| 1.6.0 | 1 of 1 | 0 of 1 | - |",
				"| 0.16.0 | 0 of 1 | 0 of 1 | 1 of 1 |");
	}

	// a column of counts: the check's name, not the validation page's cell
	@Test
	void lines_theTable_headsEachCheckByItsName() {
		List<String> lines = DevMechanismTable.lines(List.of("1.6.0"), Map.of());

		assertThat(lines).anyMatch((line) -> line.startsWith("| Engine |")
				&& line.endsWith("| Same container CPU-bound at both knees, or none |"));
	}

	@Test
	void lines_anEngineWithoutCountedRuns_showsDashes() {
		List<String> lines = DevMechanismTable.lines(List.of("0.14.0"), Map.of());

		assertThat(lines).contains("| 0.14.0 | - | - | - |");
	}

}
