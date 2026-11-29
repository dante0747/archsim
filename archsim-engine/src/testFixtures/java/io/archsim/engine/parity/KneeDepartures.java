package io.archsim.engine.parity;

import java.util.List;
import java.util.Map;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.parity.JsonDiff;

/**
 * Where the Java's breaking point departs from the frozen engine's (ADR-0119), and how it
 * is compared with it all the same.
 * <ul>
 * <li>A sweep's analysis: the Java's knee is the highest load that meets the objectives,
 * interpolated between the last step that meets them and the first that does not, and
 * where the design stops keeping up is its saturation; Python called that step the knee.
 * Once the Java saturates at Python's knee's step, for the same reason, at the highest
 * throughput Python's steps reached up to it, and its knee lies from the heaviest step
 * Python found within the objectives up to the step after it, Python's knee, its reason
 * and its verdict stand in place of the Java's knee, saturation and verdict, in Python's
 * order.</li>
 * <li>A check's measurement: the Java's knee is interpolated between its grid's steps,
 * Python's was the heaviest step within the objectives. Once the Java's lies from
 * Python's up to the grid's next step, Python's knee and the sweep's verdict stand in its
 * place; so do the knees in the breaking point's regression, and the breaking point in
 * the check's headline as {@link KneeTextDepartures} reads it, which reads the check's
 * text too.</li>
 * </ul>
 */
public final class KneeDepartures {

	private static final String KNEE = "knee";

	private static final String KNEE_REASON = "kneeReason";

	private static final String KNEE_VERDICT = "kneeVerdict";

	private static final String KNEE_RESOLUTION = "kneeResolution";

	private static final String SATURATION = "saturation";

	private static final String HEADLINE = "headline";

	private static final String RPS = "rps";

	private KneeDepartures() {
	}

	/**
	 * The Java's output, read as Python's where its breaking point departs so.
	 * @param java the Java's output
	 * @param python Python's output of the same call
	 * @return the Java's output where it holds no breaking point; else a copy, read as
	 * Python's where it departs
	 * @throws AssertionError when a departing figure is not where the rule puts it
	 */
	public static JsonNode asRecorded(JsonNode java, JsonNode python) {
		boolean sweeps = java.findValue(SATURATION) != null || java.findValue(KNEE_VERDICT) != null;
		return sweeps ? walk(java, python) : java;
	}

	// the Java's output, each analysis and measurement in it read as Python's
	private static JsonNode walk(JsonNode java, JsonNode python) {
		if (java instanceof ObjectNode javaObject && python instanceof ObjectNode pythonObject) {
			return object(javaObject, pythonObject);
		}
		if (java instanceof ArrayNode javaArray && python instanceof ArrayNode pythonArray
				&& javaArray.size() == pythonArray.size()) {
			ArrayNode copy = JsonNodeFactory.instance.arrayNode();
			for (int i = 0; i < javaArray.size(); i++) {
				copy.add(walk(javaArray.get(i), pythonArray.get(i)));
			}
			return copy;
		}
		return java.deepCopy();
	}

	// an object: an analysis or a measurement read as Python's, or each of its fields; a
	// check's breaking point read as Python's too
	private static ObjectNode object(ObjectNode java, ObjectNode python) {
		if (java.has(SATURATION) && python.has(KNEE_REASON)) {
			return analysis(java, python);
		}
		if (java.has(KNEE_VERDICT) && python.has(KNEE_VERDICT)) {
			return measurement(java, python);
		}
		ObjectNode copy = java.deepCopy();
		for (Map.Entry<String, JsonNode> field : java.properties()) {
			JsonNode pythons = python.get(field.getKey());
			if (pythons != null) {
				copy.set(field.getKey(), walk(field.getValue(), pythons));
			}
		}
		if (copy.has("regressions") && copy.has(HEADLINE)) {
			check(java, python, copy);
		}
		return copy;
	}

	// a sweep's analysis: Python's knee, its reason and its verdict in place of the
	// Java's, once the Java saturates and finds its knee where Python's steps put them
	private static ObjectNode analysis(ObjectNode java, ObjectNode python) {
		requireSaturationAtPythonsKnee(java, python);
		requireKneeAfterPythonsBest(java, python);
		ObjectNode read = JsonNodeFactory.instance.objectNode();
		for (String name : python.propertyNames()) {
			boolean departs = KNEE.equals(name) || KNEE_REASON.equals(name) || "verdict".equals(name);
			JsonNode javas = java.get(name);
			if (departs) {
				read.set(name, python.get(name).deepCopy());
			}
			else if (javas != null) {
				read.set(name, walk(javas, python.get(name)));
			}
		}
		return read;
	}

	// the Java saturates where Python's knee was, for the same reason, at the highest
	// throughput Python's steps reached up to it; or neither saturates
	private static void requireSaturationAtPythonsKnee(ObjectNode java, ObjectNode python) {
		JsonNode saturation = java.path(SATURATION);
		JsonNode knee = python.path(KNEE);
		boolean saturates = saturation.isObject();
		boolean atPythonsKnee = close(saturation.path("step"), knee.path(RPS))
				&& saturation.path("reason").equals(python.path(KNEE_REASON))
				&& close(saturation.path(RPS), plateau(python.path("rows"), knee));
		boolean elsewhere = saturates && !atPythonsKnee;
		if (saturates != knee.isObject() || elsewhere) {
			throw new AssertionError("the Java saturates at " + saturation + ", where Python's knee was "
					+ knee.path(RPS) + " (" + python.path(KNEE_REASON) + ")");
		}
	}

	// the highest throughput steps reached up to and including the knee's
	private static JsonNode plateau(JsonNode rows, JsonNode knee) {
		double plateau = 0;
		for (JsonNode row : rows) {
			plateau = Math.max(plateau, row.path("throughput").asDouble(0.0));
			if (row.equals(knee)) {
				break;
			}
		}
		return JsonNodeFactory.instance.numberNode(plateau);
	}

	// the Java's knee lies from the heaviest step Python found within the objectives
	// up to the step after it: below the lightest step where Python found none, and
	// above the heaviest where every step met them
	private static void requireKneeAfterPythonsBest(ObjectNode java, ObjectNode python) {
		JsonNode knee = java.path(KNEE);
		JsonNode rows = python.path("rows");
		JsonNode best = python.path("maxWithinSlo");
		int after = 0;
		for (int i = 0; i < rows.size(); i++) {
			if (rows.get(i).equals(best)) {
				after = i + 1;
			}
		}
		JsonNode met = knee.path("met");
		JsonNode missed = knee.path("missed");
		boolean fromBest = best.isObject() ? close(met, best.path(RPS)) : isAbsent(met);
		boolean toTheNext = (after < rows.size()) ? close(missed, rows.get(after).path(RPS)) : isAbsent(missed);
		boolean between = isAbsent(knee.path(RPS)) || inStep(knee.path(RPS), met, missed);
		if (!fromBest || !toTheNext || !between) {
			throw new AssertionError("the Java's knee " + knee + " is not from Python's heaviest step within the "
					+ "objectives, " + best.path(RPS) + ", up to the step after it");
		}
	}

	// whether a knee is the load of the step that met the objectives, or lies above
	// it and below the step that missed them, which may share its load
	private static boolean inStep(JsonNode knee, JsonNode met, JsonNode missed) {
		return knee.isNumber() && met.isNumber() && missed.isNumber()
				&& inTheStepAbove(knee.doubleValue(), met.doubleValue(), missed.doubleValue() - met.doubleValue());
	}

	// a check's measurement: Python's knee and verdict in place of the Java's, once the
	// Java's knee lies in the grid's step above Python's
	private static ObjectNode measurement(ObjectNode java, ObjectNode python) {
		requireInTheStepAbove(java.path(KNEE), python.path(KNEE), python.path(KNEE_RESOLUTION).asDouble(0.0));
		ObjectNode copy = java.deepCopy();
		copy.set(KNEE, python.path(KNEE).deepCopy());
		copy.set(KNEE_VERDICT, python.path(KNEE_VERDICT).deepCopy());
		return copy;
	}

	// a check: the knees in the breaking point's regression and its headline read as
	// Python's, once they lie in the grid's step above Python's
	private static void check(ObjectNode java, ObjectNode python, ObjectNode read) {
		JsonNode regressions = read.path("regressions");
		JsonNode pythons = python.path("regressions");
		for (int i = 0; i < regressions.size() && i < pythons.size(); i++) {
			if (regressions.get(i) instanceof ObjectNode row && isKnee(row) && isKnee(pythons.get(i))) {
				kneeRowAsRecorded(row, pythons.get(i));
			}
		}
		double step = Math.max(python.path("current").path(KNEE_RESOLUTION).asDouble(0.0),
				python.path("baseline").path(KNEE_RESOLUTION).asDouble(0.0));
		read.put(HEADLINE, KneeTextDepartures.headlineAsRecorded(java.path(HEADLINE).stringValue(""),
				python.path(HEADLINE).stringValue(""), step));
	}

	// a breaking point's regression: Python's knees and the change between them in place
	// of the Java's, once each lies in the grid's step above Python's; the rest compared
	private static void kneeRowAsRecorded(ObjectNode row, JsonNode python) {
		double step = python.path("resolution").asDouble(0.0);
		for (String knee : List.of("baseline", "current")) {
			requireInTheStepAbove(row.path(knee), python.path(knee), step);
			row.set(knee, python.path(knee).deepCopy());
		}
		row.set("change", python.path("change").deepCopy());
	}

	// a knee from Python's up to the grid's step above it, or neither swept to one
	private static void requireInTheStepAbove(JsonNode java, JsonNode python, double step) {
		boolean neither = isAbsent(java) && isAbsent(python);
		boolean inTheStep = java.isNumber() && python.isNumber()
				&& inTheStepAbove(java.doubleValue(), python.doubleValue(), step);
		if (!neither && !inTheStep) {
			throw new AssertionError("the Java's knee " + java + " is not in the step above Python's " + python
					+ " (a step of " + step + ")");
		}
	}

	// whether a knee is another, or lies above it and below the grid's next step
	private static boolean inTheStepAbove(double java, double python, double step) {
		boolean above = java > python && java < python + step;
		return JsonDiff.close(java, python) || above;
	}

	private static boolean isKnee(JsonNode row) {
		return KNEE.equals(row.path("metric").stringValue(""));
	}

	private static boolean isAbsent(JsonNode value) {
		return value.isNull() || value.isMissingNode();
	}

	private static boolean close(JsonNode first, JsonNode second) {
		return first.isNumber() && second.isNumber() && JsonDiff.close(first.doubleValue(), second.doubleValue());
	}

}
