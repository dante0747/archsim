package io.archsim.benchmarks;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.results.ResultFiles;
import io.archsim.engine.version.EngineVersions;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code calibration-check} in a repository of its own: java-hot-row's first two kept
 * runs, which no later campaign changes, simulated on the engine at every rate of their
 * staircases.
 */
class CalibrationCheckCommandTests {

	private static final RepositoryLayout REPOSITORY = RepositoryLayout.current();

	private static final Clock NOON = Clock.fixed(Instant.parse("2026-12-02T12:34:56Z"), ZoneOffset.UTC);

	@Test
	void calibrationCheck_keptRunsWithoutAFile_writesEachRunsFileAndSaysSo(@TempDir Path root) throws IOException {
		RepositoryLayout layout = repository(root);
		StringWriter out = new StringWriter();

		int exitCode = commandLine(layout, out).execute("calibration-check");

		assertThat(exitCode).isZero();
		assertThat(out.toString().lines()).endsWith(
				"[12:34:56] wrote benchmarks/results/java-hot-row/run-1/calibration-check.json",
				"[12:34:56] wrote benchmarks/results/java-hot-row/run-2/calibration-check.json",
				"[12:34:56] calibration-check: 2 of 2 kept runs' files written");
	}

	@Test
	void calibrationCheck_keptRuns_changesNoRecordedFile(@TempDir Path root) throws IOException {
		RepositoryLayout layout = repository(root);
		Map<Path, String> recorded = files(layout.results());

		commandLine(layout, new StringWriter()).execute("calibration-check");

		assertThat(files(layout.results())).containsAllEntriesOf(recorded).hasSize(recorded.size() + 2);
	}

	// the engine in this process and the date, and a rate per step of the staircase:
	// run-2's went 50, 218, 372 and 438 req/s
	@Test
	void calibrationCheck_keptRuns_recordsWhatCheckedEachRate(@TempDir Path root) throws IOException {
		RepositoryLayout layout = repository(root);

		commandLine(layout, new StringWriter()).execute("calibration-check");

		JsonNode file = ResultFiles.read(layout.results().resolve("java-hot-row/run-2/calibration-check.json"))
			.orElseThrow();
		assertThat(file.get("at").stringValue()).isEqualTo("2026-12-02T12:34:56Z");
		assertThat(file.get("engineVersion").stringValue()).isEqualTo(EngineVersions.ENGINE);
		assertThat(file.get("rates").valueStream().map((rate) -> rate.get("rateRps").doubleValue()))
			.containsExactly(50.0, 218.0, 372.0, 438.0);
	}

	private static RepositoryLayout repository(Path root) throws IOException {
		RepositoryLayout layout = new RepositoryLayout(root);
		for (String run : List.of("run-1", "run-2")) {
			ResultCopies.copyWithoutCalibrationChecks(REPOSITORY.results().resolve("java-hot-row").resolve(run),
					layout.results().resolve("java-hot-row").resolve(run));
		}
		return layout;
	}

	// every file under a folder, with its text
	private static Map<Path, String> files(Path folder) throws IOException {
		Map<Path, String> texts = new LinkedHashMap<>();
		try (Stream<Path> files = Files.walk(folder)) {
			for (Path file : files.filter(Files::isRegularFile).toList()) {
				texts.put(file, Files.readString(file));
			}
		}
		return texts;
	}

	private static CommandLine commandLine(RepositoryLayout layout, StringWriter out) {
		PrintWriter writer = new PrintWriter(out, true);
		return Benchmarks.commandLine(Setups.onThisMachine(layout, new HarnessLog(writer, NOON)))
			.setOut(writer)
			.setErr(writer);
	}

}
