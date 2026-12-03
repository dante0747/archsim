package io.archsim.benchmarks.consistency;

import java.util.Comparator;
import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.comparison.CoresCheck;
import io.archsim.benchmarks.comparison.CoresCheck.PartCores;
import io.archsim.benchmarks.comparison.P95Tolerance;
import io.archsim.benchmarks.comparison.RelativeError;
import io.archsim.benchmarks.experiments.Objective;
import io.archsim.benchmarks.values.PythonValues;

/**
 * Whether a run's model agrees with its calibration, four ways: it meets the objective at
 * every calibrated rate the stack met it at; at the top pass, its median without the
 * client's network is no higher than the measured one, so that the network has room (the
 * anchor floors the client's latency at zero, ADR-0125); at those same rates its p95 is
 * within criterion 2's tolerance ({@link P95Tolerance}); and every container's busy cores
 * are within {@link io.archsim.benchmarks.comparison.CoresTolerance} at every calibrated
 * rate ({@link CoresCheck}). A check the calibration cannot make is None, never passed;
 * the run is consistent when every check made passes, and not judged (None) when no check
 * can be made.
 */
final class ConsistencyChecks {

	private static final String PASS = "pass";

	private static final String RATE = "rateRps";

	private static final String WITHIN = "within";

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private ConsistencyChecks() {
	}

	/**
	 * The checks of a run's calibrated rates.
	 * @param rates each rate's figures against the model's ({@link RateComparison#of})
	 * @param anchor the calibration's {@code inputs.anchor}, missing before it was kept
	 * @return each check, and whether the run is consistent: None when no check can be
	 * made
	 */
	static ObjectNode of(List<ObjectNode> rates, JsonNode anchor) {
		ObjectNode checks = NODES.objectNode();
		checks.set("objective", objective(rates));
		checks.set("clientNetwork", clientNetwork(anchor));
		checks.set("p95", p95(rates));
		checks.set("cores", CoresCheck.of(rates.stream().flatMap((rate) -> partCoresAt(rate).stream()).toList()));
		List<JsonNode> made = checks.valueStream().filter(JsonNode::isObject).toList();
		if (made.isEmpty()) {
			return checks.set("consistent", PythonValues.none());
		}
		return checks.put("consistent", made.stream().allMatch((check) -> check.get(PASS).booleanValue()));
	}

	// the rates the stack met the objective at: where the model is judged by it, and by
	// criterion 2
	private static List<ObjectNode> judged(List<ObjectNode> rates) {
		return rates.stream().filter((rate) -> Objective.isMetBy(rate.get("measured"))).toList();
	}

	// judged at the rates the stack met the objective at, and missed where the model did
	// not; None when the stack met it nowhere
	private static JsonNode objective(List<ObjectNode> rates) {
		List<ObjectNode> judged = judged(rates);
		if (judged.isEmpty()) {
			return PythonValues.none();
		}
		ArrayNode judgedAt = NODES.arrayNode();
		ArrayNode missedAt = NODES.arrayNode();
		judged.forEach((rate) -> judgedAt.add(rate.get(RATE)));
		judged.stream()
			.filter((rate) -> !Objective.isMetBy(rate.get("model")))
			.forEach((rate) -> missedAt.add(rate.get(RATE)));
		ObjectNode objective = NODES.objectNode().put(PASS, missedAt.isEmpty());
		objective.set("judgedAt", judgedAt);
		return objective.set("missedAt", missedAt);
	}

	// the model's p95 against the stack's where the stack met the objective, and the rate
	// furthest outside the tolerance: a rate outside it before any within it, however
	// many times off (3 ms decides at a few milliseconds); None when the stack met it
	// nowhere
	private static JsonNode p95(List<ObjectNode> rates) {
		List<ObjectNode> judged = judged(rates).stream().map(ConsistencyChecks::p95At).toList();
		if (judged.isEmpty()) {
			return PythonValues.none();
		}
		boolean within = judged.stream().allMatch((rate) -> rate.get(WITHIN).booleanValue());
		ObjectNode worst = judged.stream()
			.max(Comparator.comparing((ObjectNode rate) -> !rate.get(WITHIN).booleanValue())
				.thenComparingDouble(ConsistencyChecks::p95Factor))
			.orElseThrow();
		return NODES.objectNode().put(PASS, within).set("worst", worst);
	}

	private static ObjectNode p95At(ObjectNode rate) {
		JsonNode measured = rate.path("measured").path("p95");
		JsonNode model = rate.path("model").path("p95");
		ObjectNode entry = NODES.objectNode().set(RATE, rate.get(RATE));
		entry.set("measured", measured);
		entry.set("model", model);
		entry.set("ratio", model.isNumber() ? PythonValues.divide(model, measured) : PythonValues.none());
		return entry.put(WITHIN, P95Tolerance.within(measured, model));
	}

	// how many times off the model's p95 is; a model without one, infinitely
	private static double p95Factor(JsonNode entry) {
		JsonNode model = entry.get("model");
		return model.isNumber() ? P95Tolerance.factor(entry.get("measured").doubleValue(), model.doubleValue())
				: Double.POSITIVE_INFINITY;
	}

	private static JsonNode clientNetwork(JsonNode anchor) {
		JsonNode measured = anchor.path("measuredP50");
		JsonNode model = anchor.path("modelP50WithoutClientLatency");
		if (!measured.isNumber() || !model.isNumber()) {
			return PythonValues.none();
		}
		ObjectNode network = NODES.objectNode().put(PASS, model.doubleValue() <= measured.doubleValue());
		network.set(RATE, anchor.get(RATE));
		network.set("measuredP50", measured);
		network.set("modelP50WithoutClientLatency", model);
		return network.set("excess", RelativeError.of(model, measured));
	}

	// every container the passes at a rate read, with the model's figure for it
	private static List<PartCores> partCoresAt(ObjectNode rate) {
		JsonNode model = rate.path("model").path(StaircaseRates.CORES);
		return rate.path("measured")
			.path(StaircaseRates.CORES)
			.properties()
			.stream()
			.map((container) -> new PartCores(rate.get(RATE), container.getKey(), container.getValue(),
					model.path(container.getKey())))
			.toList();
	}

}
