package io.archsim.model.upgrade;

import java.util.Set;
import java.util.function.UnaryOperator;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The step to schema 1.12, from which a part's periodic loop runs at most ten times a
 * second (ADR-0121): a service's autoscaler evaluation interval, a Kubernetes cluster's
 * autoscaler scan interval and a cache's snapshot interval are at least 0.1 s. Before it
 * any interval above 0 was taken, so the step raises one above 0 and under a tenth of a
 * second to a tenth, in a part's settings and in a scenario's overrides of them, and
 * keeps every other value. An interval 1.11 refused, 0 or less, stays as written, and so
 * stays refused. One written as text stays as written too: 1.11 read it as a number and
 * took it, and 1.12 refuses it when it is under 0.1 s, for a design ArchSim saved writes
 * its numbers as numbers.
 */
final class RaiseIntervalFloors implements UnaryOperator<ObjectNode> {

	/**
	 * The intervals that have a floor, as schema 1.12 writes them: a step reads and
	 * writes the JSON of its schema, below the records that read the current one. No
	 * other setting of any part has these names.
	 */
	private static final Set<String> INTERVALS = Set.of("scaleIntervalS", "scanIntervalS", "snapshotIntervalS");

	/** The shortest interval, in seconds. */
	private static final double FLOOR_S = 0.1;

	@Override
	public ObjectNode apply(ObjectNode document) {
		raiseInParts(document.path("architecture").path("nodes"));
		raiseInOverrides(document.path("scenarios"));
		return document;
	}

	// each part's intervals under the floor
	private static void raiseInParts(JsonNode nodes) {
		for (JsonNode node : nodes) {
			if (node.path("config") instanceof ObjectNode config) {
				INTERVALS.forEach((interval) -> raise(config, interval));
			}
		}
	}

	// each scenario's overrides of a part's interval under the floor
	private static void raiseInOverrides(JsonNode scenarios) {
		for (JsonNode scenario : scenarios) {
			for (JsonNode override : scenario.path("overrides")) {
				if (override instanceof ObjectNode setting && setsAPartsInterval(setting)) {
					raise(setting, "value");
				}
			}
		}
	}

	// whether an override sets one of a part's intervals
	private static boolean setsAPartsInterval(ObjectNode override) {
		return "node".equals(override.path("target").path("kind").stringValue(""))
				&& INTERVALS.contains(override.path("path").stringValue(""));
	}

	// the value at a key raised to the floor, where it is under it
	private static void raise(ObjectNode holder, String key) {
		if (isUnderTheFloor(holder.get(key))) {
			holder.put(key, FLOOR_S);
		}
	}

	// whether a value is a JSON number above 0 and under the floor
	private static boolean isUnderTheFloor(@Nullable JsonNode value) {
		return value != null && value.isNumber() && value.doubleValue() > 0 && value.doubleValue() < FLOOR_S;
	}

}
