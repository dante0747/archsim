package io.archsim.engine.parity;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Java's summary of a group of seeds read as the frozen engine's where some runs had
 * not finished (ADR-0138): no verdict where the frozen engine gave the finished runs',
 * and how many runs have finished in its text; and nothing else.
 */
class UnfinishedSeedDeparturesTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final String PYTHON_TEXT = "Meets the objectives in 2 of 2 runs · p95 90 ms · seeds 7–9";

	private static final String JAVA_TEXT = "Meets the objectives in 2 of 2 runs · 2 of 3 runs finished"
			+ " · p95 90 ms · seeds 7–9";

	@Test
	void asRecorded_noVerdictWhileARunHadNotFinished_readsAsTheFrozenEngines() {
		JsonNode python = summary(2, "\"holds\"", PYTHON_TEXT);

		JsonNode read = UnfinishedSeedDepartures.asRecorded(summary(2, "null", JAVA_TEXT), python);

		assertThat(read).isEqualTo(python);
	}

	@Test
	void asRecorded_theSameVerdictAndHowManyFinished_readsAsTheFrozenEngines() {
		JsonNode python = summary(2, "\"borderline\"", PYTHON_TEXT);

		JsonNode read = UnfinishedSeedDepartures.asRecorded(summary(2, "\"borderline\"", JAVA_TEXT), python);

		assertThat(read).isEqualTo(python);
	}

	@Test
	void asRecorded_noVerdictWhereTheFrozenEngineFoundTheRunsBorderline_isLeftToDepart() {
		JsonNode java = summary(2, "null", JAVA_TEXT);

		JsonNode read = UnfinishedSeedDepartures.asRecorded(java, summary(2, "\"borderline\"", PYTHON_TEXT));

		assertThat(read).isSameAs(java);
	}

	@Test
	void asRecorded_anotherVerdict_isLeftToDepart() {
		JsonNode java = summary(2, "\"fails\"", JAVA_TEXT);

		JsonNode read = UnfinishedSeedDepartures.asRecorded(java, summary(2, "\"holds\"", PYTHON_TEXT));

		assertThat(read).isSameAs(java);
	}

	@Test
	void asRecorded_aTextThatDiffersOtherwise_isLeftToDepart() {
		JsonNode java = summary(2, "null", JAVA_TEXT.replace("p95 90 ms", "p95 91 ms"));

		JsonNode read = UnfinishedSeedDepartures.asRecorded(java, summary(2, "\"holds\"", PYTHON_TEXT));

		assertThat(read).isSameAs(java);
	}

	@Test
	void asRecorded_everyRunFinished_isLeftToDepart() {
		JsonNode java = summary(3, "null", PYTHON_TEXT);

		JsonNode read = UnfinishedSeedDepartures.asRecorded(java, summary(3, "\"holds\"", PYTHON_TEXT));

		assertThat(read).isSameAs(java);
	}

	// a group of three seeds, some of which finished
	private static JsonNode summary(int finished, String verdict, String text) {
		return JSON.readTree("""
				{"runs": 3, "finished": %d, "verdict": %s, "perRun": [], "text": "%s"}""".formatted(finished, verdict,
				text));
	}

}
