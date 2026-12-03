package io.archsim.benchmarks.mechanism;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

/**
 * A run's three checks of how its model reaches its knee, from its comparison and its
 * environment.
 */
class MechanismChecksTests {

	private static final JsonNode ENVIRONMENT = JsonText
		.read("{\"cpusets\": {\"api-java\": \"2,3\", \"postgres\": \"4,5\", \"k6\": \"0,1,6,7\"}}");

	@Test
	void of_aRun_makesEachCheck() {
		JsonNode checks = MechanismChecks.of(JsonText.read(Comparisons.JAVA_MIXED_LIKE), ENVIRONMENT);

		assertThat(checks.at("/cores/pass").booleanValue()).isFalse();
		assertThat(checks.at("/shape/pass").booleanValue()).isFalse();
		assertThat(checks.at("/bottleneck/pass").booleanValue()).isFalse();
	}

	// the stack's busiest container at half its CPUs at 1,000 req/s, the model's at all
	// of them at 1,200
	@Test
	void of_aRun_comparesTheBusiestContainerAtEachKnee() {
		JsonNode checks = MechanismChecks.of(JsonText.read(Comparisons.JAVA_MIXED_LIKE), ENVIRONMENT);

		assertThat(checks.at("/bottleneck/measured/share").doubleValue()).isCloseTo(0.5, within(1e-9));
		assertThat(checks.at("/bottleneck/predicted/share").doubleValue()).isCloseTo(1.0, within(1e-9));
	}

	// kafka's consumer reads behind its queue: no request waits for its CPUs
	@Test
	void of_aContainerBehindAQueue_neverBindsTheKnee() {
		JsonNode comparison = JsonText.read("""
				{"experiment": "kafka",
				 "measuredKnee": {"kneeRps": 1000.0, "bound": "interpolated"},
				 "predictedKnee": {"kneeRps": 1000.0, "bound": "interpolated"},
				 "rows": [
				  {"offeredRps": 900, "resources": {
				    "producer": {"measured": {"cores": 0.50}, "predicted": {"cores": 0.50}},
				    "consumer": {"measured": {"cores": 0.95}, "predicted": {"cores": 0.95}}}},
				  {"offeredRps": 1100, "resources": {
				    "producer": {"measured": {"cores": 0.50}, "predicted": {"cores": 0.50}},
				    "consumer": {"measured": {"cores": 0.95}, "predicted": {"cores": 0.95}}}}]}""");

		JsonNode checks = MechanismChecks.of(comparison,
				JsonText.read("{\"cpusets\": {\"producer\": \"2\", \"consumer\": \"3\"}}"));

		assertThat(checks.at("/bottleneck/measured/container").stringValue()).isEqualTo("producer");
	}

	@Test
	void of_aRunWithoutCpusets_makesNoBottleneckCheck() {
		JsonNode checks = MechanismChecks.of(JsonText.read(Comparisons.JAVA_MIXED_LIKE), JsonText.read("{}"));

		assertThat(checks.get("bottleneck").isNull()).isTrue();
		assertThat(checks.at("/cores/pass").isBoolean()).isTrue();
	}

	@Test
	void check_oneByName_isThatCheckAlone() {
		JsonNode comparison = JsonText.read(Comparisons.JAVA_MIXED_LIKE);

		assertThat(MechanismChecks.check("shape", comparison, ENVIRONMENT))
			.isEqualTo(MechanismChecks.of(comparison, ENVIRONMENT).get("shape"));
	}

	@Test
	void check_aNameThatIsNoCheck_isRefused() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> MechanismChecks.check("latency", JsonText.read(Comparisons.JAVA_MIXED_LIKE), ENVIRONMENT))
			.withMessageContaining("no check 'latency'");
	}

	@Test
	void passes_aCheckThatPassed_isTrue() {
		assertThat(MechanismChecks.passes(JsonText.read("{\"pass\": true}"))).isTrue();
	}

	@Test
	void passes_aCheckNotMade_isFalse() {
		assertThat(MechanismChecks.passes(JsonText.read("null"))).isFalse();
	}

}
