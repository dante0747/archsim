package io.archsim.benchmarks.consistency;

import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.JsonNode;

import io.archsim.model.text.PythonFormat;

/**
 * A check file in one line of the log: whether the model is consistent with its
 * calibration, and what it contradicts, and where, when it is not. The figures are the
 * file's and the validation page's.
 */
final class CheckSummary {

	private static final String OBJECTIVE = "objective";

	private static final String NETWORK = "clientNetwork";

	private static final String CORES = "cores";

	private static final String P95 = "p95";

	private CheckSummary() {
	}

	/**
	 * The line.
	 * @param file a check file's value ({@link CalibrationCheck})
	 * @return {@code consistent with its calibration}, what it contradicts, or that no
	 * check could be made
	 */
	static String of(JsonNode file) {
		JsonNode checks = file.get("checks");
		JsonNode consistent = checks.path("consistent");
		if (!consistent.isBoolean()) {
			return "no check can be made of its calibration";
		}
		if (consistent.booleanValue()) {
			return "consistent with its calibration";
		}
		List<String> contradictions = new ArrayList<>();
		if (fails(checks.path(OBJECTIVE))) {
			contradictions.add("misses the objective at " + rates(checks.path(OBJECTIVE).get("missedAt"))
					+ ", where the stack met it");
		}
		if (fails(checks.path(NETWORK))) {
			contradictions.add(
					"leaves no room for the client network at " + rate(checks.path(NETWORK).get("rateRps")) + " req/s");
		}
		if (fails(checks.path(P95))) {
			contradictions.add("p95 outside criterion 2's tolerance at "
					+ rate(checks.path(P95).get("worst").get("rateRps")) + " req/s");
		}
		if (fails(checks.path(CORES))) {
			JsonNode worst = checks.path(CORES).get("worst");
			contradictions.add("busy cores outside the tolerance (" + worst.get("container").stringValue() + " at "
					+ rate(worst.get("rateRps")) + " req/s)");
		}
		return "not consistent with its calibration: " + String.join("; ", contradictions);
	}

	// a check made, which did not pass; None is a check the calibration could not make
	private static boolean fails(JsonNode check) {
		return check.isObject() && !check.get("pass").booleanValue();
	}

	private static String rates(JsonNode rates) {
		return String.join(", ", rates.valueStream().map(CheckSummary::rate).toList()) + " req/s";
	}

	private static String rate(JsonNode rate) {
		return PythonFormat.format(rate.doubleValue(), ",.0f");
	}

}
