package io.archsim.benchmarks.consistency;

import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.comparison.RelativeError;
import io.archsim.benchmarks.experiments.ContainerNodes;
import io.archsim.benchmarks.values.PythonValues;

/**
 * One calibrated rate with the model's figures there: its p50, p95 and success rate, each
 * container's busy cores from the model's node for it, and how far each is from the
 * passes' median ({@code (model - measured) / measured}).
 */
final class RateComparison {

	/** The figures a rate has an error for, its busy cores apart. */
	private static final List<String> WITH_ERROR = List.of("p50", "p95");

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private RateComparison() {
	}

	/**
	 * A rate's measured figures against the model's.
	 * @param measured the rate and the medians of its passes
	 * @param summary the model's simulation at that rate
	 * ({@link io.archsim.benchmarks.designs.Simulations#simulate})
	 * @return the rate, how many passes ran at it, the measured and modelled figures and
	 * their errors
	 */
	static ObjectNode of(StaircaseRates.MeasuredRate measured, JsonNode summary) {
		ObjectNode rate = NODES.objectNode().set("rateRps", measured.rateRps());
		rate.put("passes", measured.passes());
		rate.set("measured", measured.figures());
		ObjectNode model = rate.putObject("model");
		StaircaseRates.K6_FIGURES.forEach((key) -> model.set(key, PythonValues.get(summary, key)));
		ObjectNode error = rate.putObject("error");
		WITH_ERROR.forEach((key) -> error.set(key, RelativeError.of(model.get(key), measured.figures().get(key))));
		JsonNode cores = measured.figures().path(StaircaseRates.CORES);
		if (cores.isObject()) {
			ObjectNode modelled = model.putObject(StaircaseRates.CORES);
			ObjectNode errors = error.putObject(StaircaseRates.CORES);
			cores.properties().forEach((container) -> {
				JsonNode predicted = modelCores(summary, container.getKey());
				modelled.set(container.getKey(), predicted);
				errors.set(container.getKey(), RelativeError.of(predicted, container.getValue()));
			});
		}
		return rate;
	}

	// a container's busy cores in the model, from its node; None where the model has no
	// node for it (the Kafka consumer and broker) or the node no CPU
	private static JsonNode modelCores(JsonNode summary, String container) {
		return ContainerNodes.of(container)
			.map((node) -> summary.path("resources").path(node).path(StaircaseRates.CORES))
			.filter(JsonNode::isNumber)
			.orElse(PythonValues.none());
	}

}
