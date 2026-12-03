package io.archsim.benchmarks.report;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.comparison.CoresTolerance;
import io.archsim.benchmarks.comparison.P95Tolerance;
import io.archsim.model.text.PythonFormat;

/**
 * The cells and words the page's check blocks share ({@link CalibrationCheckBlock},
 * {@link MechanismBlock}): a verdict, a busy-cores check with the part furthest outside
 * the tolerance, a model's p95 against the measured one, and the two tolerances in words.
 */
final class CheckCells {

	private CheckCells() {
	}

	/**
	 * The busy cores' tolerance as the page words it.
	 * @return {@code 25% or 0.1 cores}
	 */
	static String coresTolerance() {
		return PythonFormat.format(CoresTolerance.SHARE * Figures.PERCENT, ".0f") + "% or "
				+ PythonFormat.format(CoresTolerance.FLOOR_CORES, "g") + " cores";
	}

	/**
	 * Criterion 2's tolerance as the page words it.
	 * @return {@code a factor of 2 or 3 ms}
	 */
	static String p95Tolerance() {
		return "a factor of " + PythonFormat.format(P95Tolerance.FACTOR, "g") + " or "
				+ PythonFormat.format(P95Tolerance.TOLERANCE_MS, "g") + " ms";
	}

	/**
	 * A verdict.
	 * @param pass whether a check passes
	 * @return {@code yes} or {@code no}
	 */
	static String verdict(boolean pass) {
		return pass ? "yes" : "no";
	}

	/**
	 * A check's verdict.
	 * @param check the check, or None where it could not be made
	 * @return {@code yes} or {@code no}; a dash without the check
	 */
	static String verdict(JsonNode check) {
		return check.isObject() ? verdict(check.get("pass").booleanValue()) : Figures.NONE;
	}

	/**
	 * A model's p95 against the measured one, as a ratio: {@code 0.23 of the measured},
	 * or {@code 4.50 times the measured}; two decimals, so that a ratio just outside the
	 * factor of 2 never reads as 2.0.
	 * @param ratio the model's p95 over the measured one, or None
	 * @return the words; {@code no p95 in the model} without a ratio
	 */
	static String againstTheMeasured(JsonNode ratio) {
		if (!ratio.isNumber()) {
			return "no p95 in the model";
		}
		return (ratio.doubleValue() > 1.0) ? Figures.format(ratio, ".2f") + " times the measured"
				: Figures.format(ratio, ".2f") + " of the measured";
	}

	/**
	 * A busy-cores check ({@link io.archsim.benchmarks.comparison.CoresCheck}):
	 * {@code yes}, or {@code no} with the part furthest outside the tolerance, where and
	 * by how much.
	 * @param check the check, or None where it could not be made
	 * @return the cell; a dash without the check
	 */
	static String cores(JsonNode check) {
		if (!check.isObject() || check.get("pass").booleanValue()) {
			return verdict(check);
		}
		JsonNode worst = check.get("worst");
		return "no: " + PageTexts.standard().part(worst.get("container").stringValue()) + " at "
				+ Figures.rate(worst.get("rateRps")) + " req/s, " + Figures.cores(worst.get("model")) + " against "
				+ Figures.cores(worst.get("measured")) + " (" + Figures.percent(worst.get("error")) + ")";
	}

}
