package io.archsim.model.upgrade;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The step to schema 1.12, from which a part's periodic loop runs at most ten times a
 * second (ADR-0121): a service's autoscaler evaluation interval, a Kubernetes cluster's
 * autoscaler scan interval and a cache's snapshot interval are at least 0.1 s. Before it
 * any interval above 0 was taken, so the step raises one above 0 and under a tenth of a
 * second to a tenth, in a part's settings and in a scenario's overrides of them, notes
 * each raise (ADR-0139), and keeps every other value. An interval 1.11 refused, 0 or
 * less, stays as written, and so stays refused. One written as text stays as written too:
 * 1.11 read it as a number and took it, and 1.12 refuses it when it is under 0.1 s, for a
 * design ArchSim saved writes its numbers as numbers.
 */
final class RaiseIntervalFloors implements UpgradeStep {

	/**
	 * The intervals that have a floor, as schema 1.12 writes them, in the order a part's
	 * raises are noted: a step reads and writes the JSON of its schema, below the records
	 * that read the current one. No other setting of any part has these names.
	 */
	private static final List<String> INTERVALS = List.of("scaleIntervalS", "scanIntervalS", "snapshotIntervalS");

	/** The shortest interval, in seconds. */
	private static final double FLOOR_S = 0.1;

	@Override
	public ObjectNode apply(ObjectNode document, Consumer<UpgradeChange> changed) {
		for (JsonNode node : document.path("architecture").path("nodes")) {
			if (node.path("config") instanceof ObjectNode config) {
				raiseInPart(node.path("id").stringValue(""), config, changed);
			}
		}
		for (JsonNode scenario : document.path("scenarios")) {
			raiseInOverrides(scenario.path("id").stringValue(""), scenario.path("overrides"), changed);
		}
		return document;
	}

	// a part's intervals under the floor
	private static void raiseInPart(String nodeId, ObjectNode config, Consumer<UpgradeChange> changed) {
		for (String interval : INTERVALS) {
			JsonNode was = config.get(interval);
			if (isUnderTheFloor(was)) {
				config.put(interval, FLOOR_S);
				changed.accept(note(nodeId, null, interval, was));
			}
		}
	}

	// a scenario's overrides of a part's interval under the floor
	private static void raiseInOverrides(String scenarioId, JsonNode overrides, Consumer<UpgradeChange> changed) {
		for (JsonNode override : overrides) {
			if (override instanceof ObjectNode setting && setsAPartsInterval(setting)
					&& isUnderTheFloor(setting.get("value"))) {
				JsonNode was = setting.get("value");
				setting.put("value", FLOOR_S);
				String nodeId = setting.path("target").path("id").stringValue("");
				String interval = setting.path("path").stringValue("");
				changed.accept(note(nodeId, scenarioId, interval, was));
			}
		}
	}

	// the note on a part's interval, or a scenario's override of it, raised from what it
	// was
	private static UpgradeChange note(String nodeId, @Nullable String scenarioId, String interval, JsonNode was) {
		String where = nodeId + "." + interval + ((scenarioId != null) ? " in scenario " + scenarioId : "");
		return new UpgradeChange(nodeId, scenarioId, interval,
				("%s: %s s raised to %s s by the upgrade to schema 1.12, the shortest interval a periodic loop may"
						+ " have.")
					.formatted(where, seconds(was.doubleValue()), seconds(FLOOR_S)));
	}

	// whether an override sets one of a part's intervals
	private static boolean setsAPartsInterval(ObjectNode override) {
		return "node".equals(override.path("target").path("kind").stringValue(""))
				&& INTERVALS.contains(override.path("path").stringValue(""));
	}

	// whether a value is a JSON number above 0 and under the floor
	private static boolean isUnderTheFloor(@Nullable JsonNode value) {
		return value != null && value.isNumber() && value.doubleValue() > 0 && value.doubleValue() < FLOOR_S;
	}

	// seconds as the shortest decimal that reads back as the same number, without an
	// exponent: 0.05, 0.000000001
	private static String seconds(double value) {
		return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
	}

}
