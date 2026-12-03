package io.archsim.benchmarks.mechanism;

import java.util.List;
import java.util.OptionalDouble;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.comparison.P95Tolerance;
import io.archsim.benchmarks.values.PythonValues;

/**
 * The latency curve's shape apart from where it bends: the p95 at each of
 * {@link MechanismChecks#SHARES} of each side's own knee, the measured curve at the
 * measured knee's shares and the predicted one at the predicted knee's, within criterion
 * 2's tolerance ({@link P95Tolerance}). Compared at the same load, as criterion 2
 * compares them, a knee in the wrong place makes the latency look wrong too. The check
 * passes when every share judged is within, and says how many were judged.
 */
final class LatencyShape {

	private static final String WITHIN = "within";

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private LatencyShape() {
	}

	/**
	 * The check of a comparison.
	 * @param comparison a run's comparison
	 * @return whether every share judged is within, how many were judged and each share's
	 * figures; None without both knees, or when no share lies on both curves
	 */
	static JsonNode of(JsonNode comparison) {
		OptionalDouble measuredKnee = Knee.crossed(comparison.path("measuredKnee"));
		OptionalDouble predictedKnee = Knee.crossed(comparison.path("predictedKnee"));
		if (measuredKnee.isEmpty() || predictedKnee.isEmpty()) {
			return PythonValues.none();
		}
		Curves curves = new Curves(curve(comparison, "measured"), curve(comparison, "predicted"));
		ArrayNode shares = NODES.arrayNode();
		MechanismChecks.SHARES
			.forEach((share) -> shares.add(curves.at(share, measuredKnee.getAsDouble(), predictedKnee.getAsDouble())));
		List<JsonNode> judged = shares.valueStream().filter((share) -> share.get(WITHIN).isBoolean()).toList();
		if (judged.isEmpty()) {
			return PythonValues.none();
		}
		ObjectNode shape = NODES.objectNode()
			.put("pass", judged.stream().allMatch((share) -> share.get(WITHIN).booleanValue()))
			.put("judged", judged.size());
		return shape.set("shares", shares);
	}

	private static LoadCurve curve(JsonNode comparison, String side) {
		return LoadCurve.through(comparison, (row) -> row.path(side).path("p95"));
	}

	/**
	 * The measured and the predicted latency curves.
	 *
	 * @param measured the measured one
	 * @param predicted the predicted one
	 */
	private record Curves(LoadCurve measured, LoadCurve predicted) {

		// each side's p95 at its own knee's share, and whether the prediction is within
		// criterion 2's tolerance; None for the ratio and the verdict off either curve
		ObjectNode at(double share, double measuredKnee, double predictedKnee) {
			double measuredRate = share * measuredKnee;
			double predictedRate = share * predictedKnee;
			OptionalDouble measuredP95 = this.measured.logarithmicAt(measuredRate);
			OptionalDouble predictedP95 = this.predicted.logarithmicAt(predictedRate);
			ObjectNode entry = NODES.objectNode().put("share", share).put("measuredRps", measuredRate);
			entry.set("measuredP95", number(measuredP95));
			entry.put("predictedRps", predictedRate);
			entry.set("predictedP95", number(predictedP95));
			if (measuredP95.isEmpty() || predictedP95.isEmpty()) {
				entry.set("ratio", PythonValues.none());
				return entry.set(WITHIN, PythonValues.none());
			}
			entry.set("ratio", PythonValues.divide(entry.get("predictedP95"), entry.get("measuredP95")));
			return entry.put(WITHIN, P95Tolerance.within(entry.get("measuredP95"), entry.get("predictedP95")));
		}

		private static JsonNode number(OptionalDouble value) {
			return value.isPresent() ? PythonValues.number(value.getAsDouble()) : PythonValues.none();
		}

	}

}
