package io.archsim.benchmarks.experiments;

/**
 * Experiments whose measured steps arrive in bursts, for the tests of what sends and
 * simulates them, before the catalog holds one.
 */
public final class BurstyExperiments {

	/** A five-second period, its first half at 1.5 times the mean. */
	public static final Burst WAVE = new Burst(5, 1.5);

	private BurstyExperiments() {
	}

	/**
	 * pg-mixed's experiment, its measured steps in five-second bursts at 1.5 times the
	 * mean.
	 * @return the experiment
	 */
	public static Experiment pgMixed() {
		Experiment pgMixed = Experiments.standard().get("pg-mixed");
		return new Experiment(pgMixed.id(), pgMixed.stack(), pgMixed.title(), pgMixed.mix(), pgMixed.readRatio(),
				pgMixed.keys(), pgMixed.skew(), pgMixed.calibration(), pgMixed.runtime(), pgMixed.ttlS(), null, null,
				null, WAVE);
	}

}
