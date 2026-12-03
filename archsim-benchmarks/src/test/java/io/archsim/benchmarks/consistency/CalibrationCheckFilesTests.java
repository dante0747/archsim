package io.archsim.benchmarks.consistency;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.archsim.benchmarks.JsonText;
import io.archsim.benchmarks.Logs;
import io.archsim.benchmarks.RepositoryLayout;
import io.archsim.benchmarks.ResultCopies;
import io.archsim.benchmarks.resimulation.CheckStamp;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.benchmarks.results.KeptRuns;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The kept runs' {@code calibration-check.json}, on a copy of java-hot-row's first two
 * runs, which no later campaign changes: its name beside each run, its line in the log
 * and what a run it skips lacks. When a file is written, kept or written again is
 * {@code DerivedFilesTests}'. The model is stubbed: the same summary at every rate.
 */
class CalibrationCheckFilesTests {

	private static final RepositoryLayout LAYOUT = RepositoryLayout.current();

	private static final Clock NOON = Clock.fixed(Instant.parse("2026-12-02T12:34:56Z"), ZoneOffset.UTC);

	/**
	 * The model at any rate: no simulation, and a summary far too slow for the objective.
	 */
	private static final String SATURATED = """
			{"p50": 1452.2, "p95": 1916.1, "successRate": 0.69,
			 "resources": {"api": {"cores": 2.0}, "db": {"cores": 0.2}}}""";

	@Test
	void write_keptRunsWithoutAFile_writesEachRunsFileBesideItsComparison(@TempDir Path results) throws IOException {
		List<KeptRun> runs = javaHotRowRuns(results);

		List<Path> written = files(new Logs()).write(runs);

		assertThat(written).containsExactly(results.resolve("java-hot-row/run-1/calibration-check.json"),
				results.resolve("java-hot-row/run-2/calibration-check.json"));
		assertThat(written).allSatisfy((file) -> assertThat(file).exists());
	}

	@Test
	void write_aRunWhoseModelDisagrees_logsWhatItContradicts(@TempDir Path results) throws IOException {
		List<KeptRun> runs = javaHotRowRuns(results);
		Logs logs = new Logs();

		files(logs).write(runs);

		assertThat(logs.text().lines()).last()
			.isEqualTo("[12:34:56] java-hot-row (run-2): not consistent with its calibration: misses the "
					+ "objective at 50, 218, 372, 438 req/s, where the stack met it; leaves no room for the client "
					+ "network at 438 req/s; p95 outside criterion 2's tolerance at 438 req/s; busy cores outside the "
					+ "tolerance (api-java at 50 req/s)");
	}

	@Test
	void write_aRunWithoutACalibrationStaircase_writesNothingAndSaysSo(@TempDir Path results) throws IOException {
		Path folder = Files.createDirectories(results.resolve("java-hot-row"));
		Files.writeString(folder.resolve("measured.json"), "{}");
		Logs logs = new Logs();

		List<Path> written = files(logs).write(KeptRuns.of(results));

		assertThat(written).isEmpty();
		assertThat(logs.text().lines())
			.containsExactly("[12:34:56] java-hot-row (java-hot-row): skipped, no calibration staircase");
	}

	// java-hot-row's run-1 and run-2, without the checks the test writes
	private static List<KeptRun> javaHotRowRuns(Path results) throws IOException {
		for (String run : List.of("run-1", "run-2")) {
			ResultCopies.copyWithoutCalibrationChecks(LAYOUT.results().resolve("java-hot-row").resolve(run),
					results.resolve("java-hot-row").resolve(run));
		}
		return KeptRuns.of(results);
	}

	private static CalibrationCheckFiles files(Logs logs) {
		CheckStamp stamp = new CheckStamp("1.6.4", JsonText.read("{\"commit\": \"abc\"}"), NOON);
		return new CalibrationCheckFiles(
				new CalibrationCheck((experiment, inputs, rate) -> JsonText.object(SATURATED), () -> stamp),
				logs.log());
	}

}
