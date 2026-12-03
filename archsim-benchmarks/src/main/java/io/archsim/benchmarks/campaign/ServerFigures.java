package io.archsim.benchmarks.campaign;

import java.util.List;
import java.util.Optional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.values.PythonValues;

/**
 * The service's own view of a repeat, from its {@code /stats} after the window: each
 * timing it records (the handler's, its own share of it without the calls it makes, each
 * dependency call's) by its median and tail, and its runtime's garbage-collection pauses.
 * Both count from the repeat's reset, which comes before k6's warm-up, so they span the
 * warm-up as well as the window k6's figures span. Beside k6's latency they tell where a
 * request's time went: in the handler, or before the handler began.
 */
final class ServerFigures {

	/** What each timing keeps: its count, median and tail. */
	private static final List<String> FIGURES = List.of("count", "median", "p95", "p99");

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private ServerFigures() {
	}

	/**
	 * The figures of a service's statistics.
	 * @param stats its {@code /stats}
	 * @return {@code timings}, each with {@code count}, {@code median}, {@code p95} and
	 * {@code p99}, and {@code gc}, its {@code collections}, {@code pauseMs} and, where
	 * the runtime says it, {@code maxMs}; empty when the statistics hold neither
	 */
	static Optional<ObjectNode> of(JsonNode stats) {
		ObjectNode server = NODES.objectNode();
		ObjectNode timings = NODES.objectNode();
		stats.path("timings")
			.properties()
			.forEach((timing) -> timings.set(timing.getKey(), figures(timing.getValue())));
		if (!timings.isEmpty()) {
			server.set("timings", timings);
		}
		JsonNode gc = stats.path("gc");
		if (gc.has("pauseMs")) {
			server.set("gc", pauses(gc));
		}
		return server.isEmpty() ? Optional.empty() : Optional.of(server);
	}

	private static ObjectNode figures(JsonNode timing) {
		ObjectNode kept = NODES.objectNode();
		FIGURES.stream().filter(timing::has).forEach((name) -> kept.set(name, timing.get(name)));
		return kept;
	}

	private static ObjectNode pauses(JsonNode gc) {
		ObjectNode pauses = NODES.objectNode();
		pauses.set("collections", PythonValues.get(gc, "collections"));
		pauses.set("pauseMs", gc.get("pauseMs"));
		if (gc.has("max")) {
			pauses.set("maxMs", gc.get("max"));
		}
		return pauses;
	}

}
