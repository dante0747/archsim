package io.archsim.benchmarks.mechanism;

import java.util.OptionalDouble;

import tools.jackson.databind.JsonNode;

/**
 * A knee as a comparison records it: interpolated where the ladder crossed the objective,
 * or with no load at all when it lies below the ladder's first step or above its last
 * ({@link io.archsim.benchmarks.comparison.Knees#gridKnee}).
 */
final class Knee {

	/** The key of a knee's load. */
	static final String RATE = "kneeRps";

	private Knee() {
	}

	/**
	 * The load of a knee the ladder crossed.
	 * @param knee a comparison's {@code measuredKnee} or {@code predictedKnee}
	 * @return its load; empty for a knee below or above the ladder
	 */
	static OptionalDouble crossed(JsonNode knee) {
		JsonNode rate = knee.path(RATE);
		return rate.isNumber() ? OptionalDouble.of(rate.doubleValue()) : OptionalDouble.empty();
	}

}
