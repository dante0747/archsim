package io.archsim.engine.parity;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Java's judgement of a quick check's sample read as the frozen engine's where they
 * read a part's queue from different series (ADR-0134): a part's growing
 * {@code queueMean} left out, the {@code queueLength} and {@code backlog} only the frozen
 * engine read taken from its output, whether the sample was steady following from the
 * rest; and nothing else.
 */
class StationarityDeparturesTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Test
	void asRecorded_aGrowingQueueTheFrozenEngineDidNotRead_readsAsItsSteadySample() {
		JsonNode java = JSON.readTree("""
				[false, {"growing": ["api.queueMean"], "keepsUp": 0.9991, "p95Drift": 0.02,
				         "throughputDrift": 0.01}]""");
		JsonNode python = JSON.readTree("""
				[true, {"growing": [], "keepsUp": 0.9991, "p95Drift": 0.02, "throughputDrift": 0.01}]""");

		JsonNode read = StationarityDepartures.asRecorded(java, python);

		assertThat(read).isEqualTo(python);
	}

	@Test
	void asRecorded_aQueueLengthOnlyTheFrozenEngineRead_takesItFromItsOutput() {
		JsonNode java = JSON.readTree("""
				[false, {"growing": ["api.replicas", "kafka.lag"], "keepsUp": 1.0, "p95Drift": 0.0,
				         "throughputDrift": 0.0}]""");
		JsonNode python = JSON.readTree("""
				[false, {"growing": ["api.queueLength", "api.replicas", "kafka.lag"], "keepsUp": 1.0,
				         "p95Drift": 0.0, "throughputDrift": 0.0}]""");

		JsonNode read = StationarityDepartures.asRecorded(java, python);

		assertThat(read).isEqualTo(python);
	}

	@Test
	void asRecorded_aGrowingSeriesBothRead_isLeftToDepart() {
		JsonNode java = JSON.readTree("""
				[false, {"growing": ["api.replicas"], "keepsUp": 1.0, "p95Drift": 0.0, "throughputDrift": 0.0}]""");
		JsonNode python = JSON.readTree("""
				[true, {"growing": [], "keepsUp": 1.0, "p95Drift": 0.0, "throughputDrift": 0.0}]""");

		JsonNode read = StationarityDepartures.asRecorded(java, python);

		assertThat(read).isEqualTo(java);
	}

	@Test
	void asRecorded_anotherFunctionsOutput_isLeftAsItIs() {
		JsonNode java = JSON.readTree("""
				{"growing": ["api.queueMean"]}""");

		JsonNode read = StationarityDepartures.asRecorded(java, JSON.readTree("{\"growing\": []}"));

		assertThat(read).isEqualTo(java);
	}

}
