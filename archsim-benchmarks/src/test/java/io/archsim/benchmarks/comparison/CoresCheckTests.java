package io.archsim.benchmarks.comparison;

import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

import io.archsim.benchmarks.comparison.CoresCheck.PartCores;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Some parts' busy cores against the tolerance: whether every one is within it, and the
 * part furthest outside it.
 */
class CoresCheckTests {

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	@Test
	void of_partsAllWithin_passes() {
		List<PartCores> parts = List.of(part(1000, "api-java", 1.0, 1.2), part(1000, "postgres", 0.3, 0.35));

		JsonNode check = CoresCheck.of(parts);

		assertThat(check.get("pass").booleanValue()).isTrue();
	}

	// Redis is half as busy again and within its tenth of a core; the service is less far
	// off as a share and well outside its quarter
	@Test
	void of_aPartOutsideTheTolerance_failsNamingThePartFurthestOutside() {
		List<PartCores> parts = List.of(part(5450, "redis", 0.18, 0.27), part(5450, "api", 1.40, 2.00));

		JsonNode check = CoresCheck.of(parts);

		assertThat(check.get("pass").booleanValue()).isFalse();
		assertThat(check.at("/worst/container").stringValue()).isEqualTo("api");
		assertThat(check.at("/worst/model").doubleValue()).isEqualTo(2.00);
		assertThat(check.at("/worst/within").booleanValue()).isFalse();
	}

	@Test
	void of_partsAtTwoLoads_countsTheLoads() {
		List<PartCores> parts = List.of(part(500, "api", 0.5, 0.5), part(500, "postgres", 0.1, 0.1),
				part(1000, "api", 1.0, 1.0));

		JsonNode check = CoresCheck.of(parts);

		assertThat(check.get("rates").intValue()).isEqualTo(2);
	}

	@Test
	void of_noPart_isNotMade() {
		assertThat(CoresCheck.of(List.of()).isNull()).isTrue();
	}

	// the Kafka broker: measured, and no node in the model
	@Test
	void of_aPartTheModelHasNoFigureFor_isLeftOut() {
		List<PartCores> parts = List
			.of(new PartCores(NODES.numberNode(1000), "kafka", NODES.numberNode(0.55), NODES.nullNode()));

		JsonNode check = CoresCheck.of(parts);

		assertThat(check.isNull()).isTrue();
	}

	private static PartCores part(int rate, String container, double measured, double model) {
		return new PartCores(NODES.numberNode(rate), container, NODES.numberNode(measured), NODES.numberNode(model));
	}

}
