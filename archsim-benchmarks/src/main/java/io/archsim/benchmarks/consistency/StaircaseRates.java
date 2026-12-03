package io.archsim.benchmarks.consistency;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.values.PythonValues;

/**
 * A calibration staircase's rates, each with the median of what its passes measured
 * there: k6's p50, p95 and success rate, and each container's busy cores where the passes
 * read them (protocol v6 on).
 */
final class StaircaseRates {

	/** k6's figures a rate keeps, each the median over its passes. */
	static final List<String> K6_FIGURES = List.of("p50", "p95", "successRate");

	/** Each container's busy cores, in a rate's figures. */
	static final String CORES = "cores";

	private static final String RATE = "rateRps";

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private StaircaseRates() {
	}

	/**
	 * Each rate of a staircase, in load order.
	 * @param staircase the calibration's {@code staircase}: every pass kept, the top's
	 * repeats and the way down included
	 * @return each rate with how many passes ran at it and their medians
	 */
	static List<MeasuredRate> of(JsonNode staircase) {
		Map<Double, List<JsonNode>> byRate = new TreeMap<>();
		staircase.forEach(
				(pass) -> byRate.computeIfAbsent(pass.get(RATE).doubleValue(), (rate) -> new ArrayList<>()).add(pass));
		return byRate.values().stream().map(StaircaseRates::measured).toList();
	}

	private static MeasuredRate measured(List<JsonNode> passes) {
		ObjectNode figures = NODES.objectNode();
		K6_FIGURES.forEach((key) -> figures.set(key, PythonValues.median(values(passes, "/k6/" + key))));
		cores(passes).ifPresent((cores) -> figures.set(CORES, cores));
		return new MeasuredRate(passes.getFirst().get(RATE), passes.size(), figures);
	}

	// each container's median busy cores over the passes that read them; none before
	// protocol v6, whose passes read no container
	private static Optional<ObjectNode> cores(List<JsonNode> passes) {
		Set<String> containers = new LinkedHashSet<>();
		passes.forEach((pass) -> containers.addAll(pass.at("/resources/containers").propertyNames()));
		if (containers.isEmpty()) {
			return Optional.empty();
		}
		ObjectNode cores = NODES.objectNode();
		containers.forEach((container) -> cores.set(container,
				PythonValues.median(values(passes, "/resources/containers/" + container + "/cores"))));
		return Optional.of(cores);
	}

	private static List<JsonNode> values(List<JsonNode> passes, String pointer) {
		return passes.stream().map((pass) -> pass.at(pointer)).filter(JsonNode::isNumber).toList();
	}

	/**
	 * One rate of a staircase.
	 *
	 * @param rateRps the rate, as its first pass records it
	 * @param passes how many passes ran at it
	 * @param figures the medians of k6's figures over them ({@link #K6_FIGURES}), and
	 * each container's busy cores when they were read ({@link #CORES})
	 */
	record MeasuredRate(JsonNode rateRps, int passes, ObjectNode figures) {

	}

}
