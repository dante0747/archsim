package io.archsim.benchmarks.consistency;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;
import io.archsim.benchmarks.RepositoryLayout;
import io.archsim.benchmarks.experiments.Experiments;
import io.archsim.benchmarks.resimulation.CheckStamp;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.benchmarks.results.KeptRuns;
import io.archsim.benchmarks.results.ResultFiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The committed {@code calibration-check.json} files are what today's harness and engine
 * write, byte for byte, under each file's own stamp, and a run has one exactly when it
 * can be checked: the page's figures can be computed again from the runs' calibrations.
 * Each experiment's latest run, which the page shows, is checked with every build; every
 * kept run, about a minute and a half of simulation, with the parity tests
 * ({@code ./gradlew :archsim-benchmarks:parity}).
 */
class CommittedCalibrationChecksTests {

	private static final RepositoryLayout LAYOUT = RepositoryLayout.current();

	/** The stamp of a run without a file, which no committed text can match. */
	private static final CheckStamp NO_FILE = new CheckStamp("none", JsonText.read("{}"),
			Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

	@TestFactory
	Stream<DynamicTest> of_eachLatestRun_isItsCommittedFileUnderTheFilesStamp() {
		return checks(Experiments.standard()
			.all()
			.stream()
			.map((experiment) -> new KeptRun(experiment.id(), LAYOUT.results().resolve(experiment.id())))
			.toList());
	}

	@Tag("parity")
	@TestFactory
	Stream<DynamicTest> of_eachKeptRun_isItsCommittedFileUnderTheFilesStamp() {
		return checks(KeptRuns.of(LAYOUT.results()));
	}

	private static Stream<DynamicTest> checks(List<KeptRun> runs) {
		return runs.stream()
			.map((run) -> DynamicTest.dynamicTest(LAYOUT.name(run.directory()), () -> assertCommitted(run)));
	}

	private static void assertCommitted(KeptRun run) throws IOException {
		Optional<String> committed = text(run.file(KeptRun.CALIBRATION_CHECK));

		Optional<String> today = CalibrationCheck.onTheEngine(() -> stamp(committed)).of(run).map(ResultFiles::text);

		assertThat(today).isEqualTo(committed);
	}

	private static Optional<String> text(Path file) throws IOException {
		return Files.exists(file) ? Optional.of(Files.readString(file, StandardCharsets.UTF_8)) : Optional.empty();
	}

	// the committed file's own stamp
	private static CheckStamp stamp(Optional<String> committed) {
		if (committed.isEmpty()) {
			return NO_FILE;
		}
		JsonNode file = JsonText.read(committed.get());
		return new CheckStamp(file.get("engineVersion").stringValue(), file.get("provenance"),
				Clock.fixed(Instant.parse(file.get("at").stringValue()), ZoneOffset.UTC));
	}

}
