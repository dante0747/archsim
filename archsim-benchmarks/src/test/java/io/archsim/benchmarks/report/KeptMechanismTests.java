package io.archsim.benchmarks.report;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Each experiment's kept runs' mechanism checks, read from their comparisons and
 * environments: the latest run's, and the counted runs'.
 */
class KeptMechanismTests {

	/** A run whose service is at 90% of its one CPU at both knees, 1,000 req/s. */
	private static final String COMPARISON = """
			{"experiment": "pg-mixed",
			 "measuredKnee": {"kneeRps": 1000.0, "bound": "interpolated"},
			 "predictedKnee": {"kneeRps": 1000.0, "bound": "interpolated"},
			 "rows": [
			  {"offeredRps": 900, "measured": {"p95": 20.0, "successRate": 1.0},
			   "predicted": {"p95": 20.0, "successRate": 1.0},
			   "resources": {"api": {"measured": {"cores": 0.85}, "predicted": {"cores": 0.85}}}},
			  {"offeredRps": 1100, "measured": {"p95": 80.0, "successRate": 1.0},
			   "predicted": {"p95": 80.0, "successRate": 1.0},
			   "resources": {"api": {"measured": {"cores": 0.95}, "predicted": {"cores": 0.95}}}}]}""";

	/**
	 * The same run, disturbed: its first step missed the objective below one that met it.
	 */
	private static final String DISTURBED = COMPARISON
		.replace("\"measured\": {\"p95\": 20.0", "\"measured\": {\"p95\": 200.0")
		.replace("\"measured\": {\"p95\": 80.0", "\"measured\": {\"p95\": 8.0");

	private static final String ENVIRONMENT = "{\"cpusets\": {\"api\": \"2\", \"k6\": \"6,7\"}}";

	@Test
	void of_anExperimentsRuns_checksTheLatestWithItsEnvironment(@TempDir Path results) throws IOException {
		run(results.resolve("pg-mixed"), COMPARISON, ENVIRONMENT);

		KeptMechanism kept = KeptMechanism.of(results);

		JsonNode latest = Objects.requireNonNull(kept.latest().get("pg-mixed"));
		assertThat(latest.at("/bottleneck/pass").booleanValue()).isTrue();
		assertThat(latest.at("/bottleneck/measured/share").doubleValue()).isCloseTo(0.9, within(1e-9));
	}

	@Test
	void of_aDisturbedRun_isNotCounted(@TempDir Path results) throws IOException {
		run(results.resolve("pg-mixed"), COMPARISON, ENVIRONMENT);
		run(results.resolve("pg-mixed/run-1"), COMPARISON, ENVIRONMENT);
		run(results.resolve("pg-mixed/run-2"), DISTURBED, ENVIRONMENT);

		KeptMechanism kept = KeptMechanism.of(results);

		assertThat(kept.counted().get("pg-mixed")).hasSize(2);
	}

	// kafka's latest run is one: the page shows it, marked, and counts the others
	@Test
	void of_aDisturbedLatestRun_isMarked(@TempDir Path results) throws IOException {
		run(results.resolve("pg-mixed"), DISTURBED, ENVIRONMENT);
		run(results.resolve("pg-mixed/run-1"), COMPARISON, ENVIRONMENT);

		KeptMechanism kept = KeptMechanism.of(results);

		assertThat(kept.disturbedLatest()).containsExactly("pg-mixed");
		assertThat(kept.counted().get("pg-mixed")).hasSize(1);
	}

	@Test
	void of_aRunWithoutAnEnvironment_makesNoBottleneckCheck(@TempDir Path results) throws IOException {
		Files.createDirectories(results.resolve("pg-mixed"));
		Files.writeString(results.resolve("pg-mixed/measured.json"), "{}");
		Files.writeString(results.resolve("pg-mixed/comparison.json"), COMPARISON);

		KeptMechanism kept = KeptMechanism.of(results);

		assertThat(Objects.requireNonNull(kept.latest().get("pg-mixed")).get("bottleneck").isNull()).isTrue();
	}

	// a kept run is a folder with its measured.json
	private static void run(Path folder, String comparison, String environment) throws IOException {
		Files.createDirectories(folder);
		Files.writeString(folder.resolve("measured.json"), "{}");
		Files.writeString(folder.resolve("comparison.json"), comparison);
		Files.writeString(folder.resolve("environment.json"), environment);
	}

}
