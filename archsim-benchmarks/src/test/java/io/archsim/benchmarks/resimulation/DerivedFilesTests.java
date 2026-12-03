package io.archsim.benchmarks.resimulation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.archsim.benchmarks.JsonText;
import io.archsim.benchmarks.Logs;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.benchmarks.results.KeptRuns;
import io.archsim.benchmarks.results.ResultFiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A file derived from each kept run: written where there is none or its figures are not
 * today's, left as it is otherwise, and stamped anew on a rewrite. The derivation is a
 * stub: one figure per run, and none for go-pool's run, which it cannot be derived from.
 */
class DerivedFilesTests {

	private static final Clock NOON = Clock.fixed(Instant.parse("2026-12-02T12:34:56Z"), ZoneOffset.UTC);

	private static final Clock LATER = Clock.fixed(Instant.parse("2026-12-03T08:00:00Z"), ZoneOffset.UTC);

	@Test
	void write_runsWithoutAFile_writesEachBesideItsRun(@TempDir Path results) throws IOException {
		List<KeptRun> runs = runs(results, "java-mixed", "go-mixed");

		List<Path> written = files(NOON, 1, new Logs()).write(runs);

		assertThat(written).containsExactly(results.resolve("java-mixed/stub-check.json"),
				results.resolve("go-mixed/stub-check.json"));
	}

	@Test
	void write_eachRun_logsItsSummary(@TempDir Path results) throws IOException {
		Logs logs = new Logs();

		files(NOON, 1, logs).write(runs(results, "java-mixed"));

		assertThat(logs.text().lines()).containsExactly("[12:34:56] java-mixed (java-mixed): figure 1");
	}

	@Test
	void write_filesWhoseFiguresAreTodays_leavesThemAsTheyWere(@TempDir Path results) throws IOException {
		List<KeptRun> runs = runs(results, "java-mixed");
		files(NOON, 1, new Logs()).write(runs);

		List<Path> written = files(LATER, 1, new Logs()).write(runs);

		assertThat(written).isEmpty();
		assertThat(at(results.resolve("java-mixed/stub-check.json"))).isEqualTo("2026-12-02T12:34:56Z");
	}

	@Test
	void write_aFileWithOtherFigures_writesItAgain(@TempDir Path results) throws IOException {
		List<KeptRun> runs = runs(results, "java-mixed");
		files(NOON, 1, new Logs()).write(runs);

		List<Path> written = files(LATER, 2, new Logs()).write(runs);

		assertThat(written).containsExactly(results.resolve("java-mixed/stub-check.json"));
		assertThat(at(results.resolve("java-mixed/stub-check.json"))).isEqualTo("2026-12-03T08:00:00Z");
	}

	@Test
	void rewrite_filesWhoseFiguresAreTodays_stampsThemAnew(@TempDir Path results) throws IOException {
		List<KeptRun> runs = runs(results, "java-mixed");
		files(NOON, 1, new Logs()).write(runs);

		List<Path> written = files(LATER, 1, new Logs()).rewrite(runs);

		assertThat(written).containsExactly(results.resolve("java-mixed/stub-check.json"));
		assertThat(at(results.resolve("java-mixed/stub-check.json"))).isEqualTo("2026-12-03T08:00:00Z");
	}

	@Test
	void write_aRunItCannotBeDerivedFrom_writesNothingAndSaysWhatItLacks(@TempDir Path results) throws IOException {
		Logs logs = new Logs();

		List<Path> written = files(NOON, 1, logs).write(runs(results, "go-pool"));

		assertThat(written).isEmpty();
		assertThat(logs.text().lines()).containsExactly("[12:34:56] go-pool (go-pool): skipped, no stub figure");
	}

	// each experiment's latest run, with an empty measured.json, which makes it a run
	private static List<KeptRun> runs(Path results, String... experiments) throws IOException {
		for (String experiment : experiments) {
			Files.createDirectories(results.resolve(experiment));
			Files.writeString(results.resolve(experiment).resolve("measured.json"), "{}");
		}
		return KeptRuns.of(results);
	}

	// one figure for every run but go-pool's, stamped on a clock
	private static DerivedFiles files(Clock clock, int figure, Logs logs) {
		CheckStamp stamp = new CheckStamp("1.6.4", JsonText.read("{\"commit\": \"abc\"}"), clock);
		return new DerivedFiles(new DerivedFiles.Derivation("stub-check",
				(run) -> run.experiment().equals("go-pool") ? Optional.empty()
						: Optional.of(stamp.onto(JsonText.object("{\"figure\": " + figure + "}"))),
				(file) -> "figure " + file.get("figure").intValue(), "no stub figure"), logs.log());
	}

	private static String at(Path file) {
		return ResultFiles.read(file).orElseThrow().get("at").stringValue();
	}

}
