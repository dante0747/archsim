package io.archsim.benchmarks.comparison;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.values.PythonValues;

/**
 * Criterion 2's tolerance for a predicted p95 (docs/validation.md, "Proposed tier
 * thresholds"): within a factor of two of the measured one, or within 3 ms of it,
 * whichever is wider. A prediction too low fails as surely as one too high (ADR-0018).
 */
public final class P95Tolerance {

	/** How many times off a predicted p95 may be. */
	public static final double FACTOR = 2.0;

	/** How far off a predicted p95 may be instead (ms). */
	public static final double TOLERANCE_MS = 3.0;

	private P95Tolerance() {
	}

	/**
	 * How many times too high or too low a predicted p95 is: 2 for both double and half
	 * the measured one, infinite when one of them is zero and the other is not.
	 * @param measured the measured p95
	 * @param predicted the predicted p95
	 * @return the factor
	 */
	public static double factor(double measured, double predicted) {
		if (measured == predicted) {
			return 1.0;
		}
		if (measured <= 0 || predicted <= 0) {
			return Double.POSITIVE_INFINITY;
		}
		return Math.max(predicted / measured, measured / predicted);
	}

	/**
	 * Whether a predicted p95 is within the tolerance of the measured one.
	 * @param measured the measured p95, or None
	 * @param predicted the predicted p95, or None
	 * @return whether it is within; not without both
	 */
	public static boolean within(JsonNode measured, JsonNode predicted) {
		if (PythonValues.isNone(measured) || PythonValues.isNone(predicted)) {
			return false;
		}
		double was = measured.doubleValue();
		double model = predicted.doubleValue();
		return Math.abs(model - was) <= TOLERANCE_MS || factor(was, model) <= FACTOR;
	}

}
