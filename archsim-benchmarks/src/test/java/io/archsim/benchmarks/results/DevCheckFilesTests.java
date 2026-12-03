package io.archsim.benchmarks.results;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.RepositoryLayout;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The committed development checks, by engine label, experiment and calibration time.
 */
class DevCheckFilesTests {

	private static final Path RESULTS = RepositoryLayout.current().results();

	// engine 0.14.0 against every kept run, never the held-out experiments: 28 kept runs
	// less the two calibrated from one pass
	@Test
	void read_engine0140_checkedTheTunedOnRunsCalibratedFromTwoPassesOrMore() {
		Map<String, Map<String, JsonNode>> byExperiment = DevCheckFiles.read(RESULTS).getOrDefault("0.14.0", Map.of());

		assertThat(byExperiment).containsOnlyKeys("pg-mixed", "pg-hot-row", "cache-aside", "kafka");
		assertThat(byExperiment.values().stream().mapToInt(Map::size).sum()).isEqualTo(26);
	}

	// the protocols since v3 derive the same inputs today, and simulate what their
	// predictions said, step by step; v2 had no anchor
	@Test
	void read_engine0140_reproducesThePredictionsOfEveryRunWhoseInputsItDerivesAgain() {
		List<JsonNode> checks = DevCheckFiles.read(RESULTS)
			.getOrDefault("0.14.0", Map.of())
			.values()
			.stream()
			.flatMap((runs) -> runs.values().stream())
			.toList();

		assertThat(checks).filteredOn((check) -> check.get("inputsAsCalibrated").booleanValue())
			.allMatch((check) -> check.at("/sameLatencyAsPredictions/steps")
				.equals(check.at("/sameLatencyAsPredictions/of")));
		assertThat(checks).filteredOn((check) -> !check.get("inputsAsCalibrated").booleanValue())
			.extracting((check) -> check.get("results").stringValue())
			.containsExactlyInAnyOrder("pg-hot-row/run-2", "pg-mixed/run-2");
	}

}
