package io.archsim.engine.parity;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Java's comparison read as the frozen engine's where it judges a share of requests
 * on its smaller side and by the noise of the requests counted (ADR-0136): a verdict on
 * the same two figures that points the way they moved, or calls them about the same,
 * reads as the frozen engine's, with its sentence on the success rate; and nothing else.
 */
class RequestShareDeparturesTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final String SENTENCE = "\"Success rate changed from 99.3% to 100.0%.\"";

	@Test
	void asRecorded_aSuccessRateTheFrozenEngineCalledTheSame_readsAsItsSame() {
		JsonNode python = comparison("same", "same", "");
		JsonNode java = comparison("better", "better", SENTENCE);

		JsonNode read = RequestShareDepartures.asRecorded(java, python);

		assertThat(read).isEqualTo(python);
	}

	@Test
	void asRecorded_aShareTheJavaCallsTheSameWithinItsNoise_readsAsTheFrozenEngines() {
		JsonNode python = comparison("better", "better", SENTENCE);
		JsonNode java = comparison("same", "same", "");

		JsonNode read = RequestShareDepartures.asRecorded(java, python);

		assertThat(read).isEqualTo(python);
	}

	@Test
	void asRecorded_aVerdictAgainstTheChange_isLeftToDepart() {
		JsonNode python = comparison("same", "same", "");
		JsonNode java = comparison("worse", "better", SENTENCE);

		JsonNode read = RequestShareDepartures.asRecorded(java, python);

		assertThat(read).isSameAs(java);
	}

	@Test
	void asRecorded_otherFigures_areLeftToDepart() {
		JsonNode python = comparison("same", "same", "");
		JsonNode java = JSON.readTree("""
				{"kpis": [{"key": "successRate", "better": "higher", "a": 0.99, "b": 1.0, "verdict": "better"},
				          {"key": "errorRate", "better": "lower", "a": 0.0069, "b": 0.0, "verdict": "better"}],
				 "explanations": ["Inputs differ.", "Success rate changed from 99.0% to 100.0%."]}""");

		JsonNode read = RequestShareDepartures.asRecorded(java, python);

		assertThat(read).isSameAs(java);
	}

	@Test
	void asRecorded_explanationsThatDifferOtherwise_areLeftToDepart() {
		JsonNode python = comparison("same", "same", "");
		JsonNode java = comparison("better", "better", SENTENCE + ", \"p95 latency dropped.\"");

		JsonNode read = RequestShareDepartures.asRecorded(java, python);

		assertThat(read).isSameAs(java);
	}

	@Test
	void asRecorded_anotherFunctionsOutput_isLeftAsItIs() {
		JsonNode java = JSON.readTree("[true, {\"growing\": []}]");

		JsonNode read = RequestShareDepartures.asRecorded(java, comparison("same", "same", ""));

		assertThat(read).isSameAs(java);
	}

	// success 99.31% to 100%, errors 0.69% to 0, and the sentences after the inputs'
	private static JsonNode comparison(String successVerdict, String errorVerdict, String sentences) {
		return JSON.readTree("""
				{"kpis": [{"key": "successRate", "better": "higher", "a": 0.9931, "b": 1.0, "verdict": "%s"},
				          {"key": "errorRate", "better": "lower", "a": 0.0069, "b": 0.0, "verdict": "%s"}],
				 "explanations": ["Inputs differ."%s]}""".formatted(successVerdict, errorVerdict,
				sentences.isEmpty() ? "" : ", " + sentences));
	}

}
