package io.archsim.engine.simulator;

import io.archsim.model.text.PythonFormat;

/**
 * How a run past one of its limits says so: which limit, the simulated time it reached,
 * and what to change, in the Python engine's words for its wall-clock limit.
 */
final class LimitMessage {

	/** What to change for a run past its time or its events. */
	static final String REDUCE_THE_LOAD = "Reduce RPS, duration, fan-out or model size.";

	private static final double MS_PER_SECOND = 1000.0;

	private LimitMessage() {
	}

	/**
	 * A run's refusal.
	 * @param limit the limit it went past, such as {@code wall-clock limit of 300 s}
	 * @param simulatedMs the simulated time it reached
	 * @param change what to change
	 * @return such as
	 * {@code Simulation exceeded the wall-clock limit of 300 s at simulated
	 * time 12.3 s. Reduce RPS, duration, fan-out or model size.}
	 */
	static String exceeded(String limit, double simulatedMs, String change) {
		return "Simulation exceeded the " + limit + " at simulated time "
				+ PythonFormat.format(simulatedMs / MS_PER_SECOND, ".1f") + " s. " + change;
	}

}
