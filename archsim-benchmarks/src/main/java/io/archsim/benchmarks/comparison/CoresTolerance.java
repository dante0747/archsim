package io.archsim.benchmarks.comparison;

/**
 * How far a part's predicted busy cores may be from its measured ones and still count as
 * right: a quarter of the measured cores, or a tenth of a core, whichever is wider.
 */
public final class CoresTolerance {

	/** The share of the measured busy cores a prediction may be off by. */
	public static final double SHARE = 0.25;

	/**
	 * The busy cores a prediction may be off by however idle the part (a tenth of a
	 * core).
	 */
	public static final double FLOOR_CORES = 0.1;

	private CoresTolerance() {
	}

	/**
	 * Whether a prediction is within the tolerance.
	 * @param measured the measured busy cores
	 * @param predicted the predicted busy cores
	 * @return whether it is within
	 */
	public static boolean within(double measured, double predicted) {
		return deviation(measured, predicted) <= 1.0;
	}

	/**
	 * How far a prediction is from the measurement, in tolerances: 1 at the tolerance's
	 * edge, 2 at twice it.
	 * @param measured the measured busy cores
	 * @param predicted the predicted busy cores
	 * @return the distance over the tolerance
	 */
	public static double deviation(double measured, double predicted) {
		return Math.abs(predicted - measured) / Math.max(SHARE * measured, FLOOR_CORES);
	}

}
