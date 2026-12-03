package io.archsim.benchmarks.mechanism;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every modelled container's busy cores at every step at or below both knees, within the
 * tolerance.
 */
class StepCoresTests {

	@Test
	void of_aContainerBeyondTheToleranceUpToBothKnees_failsNamingIt() {
		JsonNode cores = StepCores.of(JsonText.read(Comparisons.JAVA_MIXED_LIKE));

		assertThat(cores.get("pass").booleanValue()).isFalse();
		assertThat(cores.at("/worst/container").stringValue()).isEqualTo("api-java");
		assertThat(cores.at("/worst/rateRps").intValue()).isEqualTo(900);
		assertThat(cores.at("/worst/model").doubleValue()).isEqualTo(1.40);
	}

	// the step at 1,100 req/s is past the measured knee, where the model's CPU is the
	// knee's error, not the resource model's
	@Test
	void of_containersWithinTheToleranceUpToBothKnees_pass() {
		String within = Comparisons.JAVA_MIXED_LIKE.replace("\"cores\": 1.40", "\"cores\": 1.10");

		JsonNode cores = StepCores.of(JsonText.read(within));

		assertThat(cores.get("pass").booleanValue()).isTrue();
		assertThat(cores.get("rates").intValue()).isEqualTo(3);
	}

	@Test
	void of_aComparisonWithoutResources_makesNoCheck() {
		JsonNode cores = StepCores.of(JsonText.read(Comparisons.WITHOUT_RESOURCES));

		assertThat(cores.isNull()).isTrue();
	}

}
