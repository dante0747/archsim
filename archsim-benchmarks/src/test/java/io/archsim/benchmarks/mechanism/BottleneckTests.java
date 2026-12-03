package io.archsim.benchmarks.mechanism;

import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * What bounds each side's knee: the busiest container's busy cores over the CPUs its
 * cpuset gives it, at its own knee, CPU-bound from 85%.
 */
class BottleneckTests {

	private static final Map<String, Integer> CPUS = Map.of("api-java", 2, "postgres", 2, "k6", 4);

	@Test
	void of_aStackBelowTheLineWhereTheModelIsAtItsCpus_disagrees() {
		JsonNode bottleneck = Bottleneck.of(JsonText.read(comparison(1.20, 1.60, 1.80, 2.00)), CPUS);

		assertThat(bottleneck.get("pass").booleanValue()).isFalse();
		assertThat(bottleneck.at("/measured/container").stringValue()).isEqualTo("api-java");
		assertThat(bottleneck.at("/measured/share").doubleValue()).isCloseTo(0.70, within(1e-9));
		assertThat(bottleneck.at("/measured/cpuBound").booleanValue()).isFalse();
		assertThat(bottleneck.at("/predicted/share").doubleValue()).isCloseTo(0.975, within(1e-9));
		assertThat(bottleneck.at("/predicted/cpuBound").booleanValue()).isTrue();
	}

	@Test
	void of_bothCpuBoundOnTheSameContainer_agrees() {
		JsonNode bottleneck = Bottleneck.of(JsonText.read(comparison(1.60, 2.00, 1.80, 2.00)), CPUS);

		assertThat(bottleneck.get("pass").booleanValue()).isTrue();
		assertThat(bottleneck.at("/measured/share").doubleValue()).isCloseTo(0.90, within(1e-9));
	}

	// a knee set by a pool, a lock or the tail, on both sides
	@Test
	void of_neitherCpuBound_agrees() {
		JsonNode bottleneck = Bottleneck.of(JsonText.read(comparison(0.40, 0.60, 0.50, 0.70)), CPUS);

		assertThat(bottleneck.get("pass").booleanValue()).isTrue();
		assertThat(bottleneck.at("/measured/cpuBound").booleanValue()).isFalse();
		assertThat(bottleneck.at("/predicted/cpuBound").booleanValue()).isFalse();
	}

	// PostgreSQL's CPUs bind the stack, the service's the model
	@Test
	void of_cpuBoundOnDifferentContainers_disagrees() {
		String postgresBound = comparison(1.20, 1.60, 1.80, 2.00)
			.replace("\"measured\": {\"cores\": 0.60}", "\"measured\": {\"cores\": 1.70}")
			.replace("\"measured\": {\"cores\": 0.80}", "\"measured\": {\"cores\": 1.90}");

		JsonNode bottleneck = Bottleneck.of(JsonText.read(postgresBound), CPUS);

		assertThat(bottleneck.get("pass").booleanValue()).isFalse();
		assertThat(bottleneck.at("/measured/container").stringValue()).isEqualTo("postgres");
		assertThat(bottleneck.at("/predicted/container").stringValue()).isEqualTo("api-java");
	}

	@Test
	void of_aKneeThatIsOnlyABound_makesNoCheck() {
		String above = comparison(1.20, 1.60, 1.80, 2.00).replace(
				"\"measuredKnee\": {\"kneeRps\": 1000.0, \"bound\": \"interpolated\"}",
				"\"measuredKnee\": {\"kneeRps\": null, \"bound\": \"above\"}");

		JsonNode bottleneck = Bottleneck.of(JsonText.read(above), CPUS);

		assertThat(bottleneck.isNull()).isTrue();
	}

	@Test
	void of_noContainerWithItsCpus_makesNoCheck() {
		JsonNode bottleneck = Bottleneck.of(JsonText.read(comparison(1.20, 1.60, 1.80, 2.00)), Map.of());

		assertThat(bottleneck.isNull()).isTrue();
	}

	@Test
	void of_aContainerWithoutItsCpus_isLeftOut() {
		JsonNode bottleneck = Bottleneck.of(JsonText.read(comparison(1.20, 1.60, 1.80, 2.00)), Map.of("postgres", 2));

		assertThat(bottleneck.at("/measured/container").stringValue()).isEqualTo("postgres");
		assertThat(bottleneck.at("/measured/cores").doubleValue()).isCloseTo(0.70, within(1e-9));
	}

	// both containers at 0.70 cores, 0.35 of their two CPUs, at the stack's knee: the
	// first by name
	@Test
	void of_twoContainersEquallyBusy_namesTheFirstByName() {
		JsonNode bottleneck = Bottleneck.of(JsonText.read(comparison(0.60, 0.80, 1.80, 2.00)), CPUS);

		assertThat(bottleneck.at("/measured/container").stringValue()).isEqualTo("api-java");
	}

	/**
	 * java-mixed's pattern: the stack's knee at 1,000 req/s and the model's at 1,050,
	 * both between the steps at 900 and 1,100 req/s, PostgreSQL far from its CPUs on both
	 * sides.
	 * @param stack900 the service's measured cores at 900 req/s
	 * @param stack1100 at 1,100 req/s
	 * @param model900 the model's at 900 req/s
	 * @param model1100 at 1,100 req/s
	 * @return the comparison
	 */
	private static String comparison(double stack900, double stack1100, double model900, double model1100) {
		return """
				{"measuredKnee": {"kneeRps": 1000.0, "bound": "interpolated"},
				 "predictedKnee": {"kneeRps": 1050.0, "bound": "interpolated"},
				 "rows": [
				  {"offeredRps": 900, "resources": {
				    "api-java": {"measured": {"cores": %s}, "predicted": {"cores": %s}},
				    "postgres": {"measured": {"cores": 0.60}, "predicted": {"cores": 1.00}}}},
				  {"offeredRps": 1100, "resources": {
				    "api-java": {"measured": {"cores": %s}, "predicted": {"cores": %s}},
				    "postgres": {"measured": {"cores": 0.80}, "predicted": {"cores": 1.20}}}}],
				 "kneeSearchRows": []}""".formatted(stack900, model900, stack1100, model1100);
	}

}
