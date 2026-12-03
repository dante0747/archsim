package io.archsim.benchmarks.resimulation;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The stamp of what runs now in a repository, which a development check, a range fit, a
 * run's baselines and its calibration check are written under, and which two files of the
 * same figures may differ in.
 */
class CheckStampTests {

	private static final Clock NOON = Clock.fixed(Instant.parse("2026-11-13T12:34:56Z"), ZoneOffset.UTC);

	@Test
	void of_aRepositoryALabelAndAClock_keepsTheLabelAndTheClock(@TempDir Path repository) {
		CheckStamp stamp = CheckStamp.of("1.5.0-port", repository, NOON);

		assertThat(stamp.label()).isEqualTo("1.5.0-port");
		assertThat(stamp.clock()).isSameAs(NOON);
	}

	// what a run's predictions record: git's ids are None where the folder is no
	// repository
	@Test
	void of_aRepositoryALabelAndAClock_recordsTheProvenanceOfWhatRunsThere(@TempDir Path repository) {
		CheckStamp stamp = CheckStamp.of("1.5.0-port", repository, NOON);

		assertThat(stamp.provenance().propertyNames()).containsExactly("commit", "engineSources", "javaBuild",
				"harnessHash", "dirty", "machineId");
	}

	@Test
	void onto_aFile_writesWhenByWhichEngineAndWhichBuild() {
		CheckStamp stamp = new CheckStamp("1.6.4", JsonText.read("{\"commit\": \"abc\"}"), NOON);

		ObjectNode file = stamp.onto(JsonText.object("{\"experiment\": \"go-pool\"}"));

		assertThat(file.propertyNames()).containsExactly("experiment", "at", "engineVersion", "provenance");
		assertThat(file.get("at").stringValue()).isEqualTo("2026-11-13T12:34:56Z");
		assertThat(file.at("/provenance/commit").stringValue()).isEqualTo("abc");
	}

	@Test
	void sameFigures_filesThatDifferInTheirStampAlone_areTheSame() {
		ObjectNode file = new CheckStamp("1.6.4", JsonText.read("{\"commit\": \"abc\"}"), NOON)
			.onto(JsonText.object("{\"knee\": 1000}"));
		ObjectNode later = file.deepCopy().put("at", "2026-12-03T08:00:00Z").put("engineVersion", "1.6.5");

		assertThat(CheckStamp.sameFigures(file, later)).isTrue();
	}

	@Test
	void sameFigures_filesWithOtherFigures_areNotTheSame() {
		ObjectNode file = new CheckStamp("1.6.4", JsonText.read("{\"commit\": \"abc\"}"), NOON)
			.onto(JsonText.object("{\"knee\": 1000}"));
		ObjectNode other = file.deepCopy().put("knee", 1100);

		assertThat(CheckStamp.sameFigures(file, other)).isFalse();
	}

}
