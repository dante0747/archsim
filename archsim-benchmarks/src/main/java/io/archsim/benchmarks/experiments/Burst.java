package io.archsim.benchmarks.experiments;

import java.util.ArrayList;
import java.util.List;

/**
 * Arrivals in bursts at a step's mean rate: a square wave whose first half of each period
 * sends {@code factor} times the mean and whose second half sends {@code 2 - factor}
 * times it, each edge {@value #EDGE_MS} ms long. k6 sends it ({@code load.js}'s
 * {@code BURST}) and a design simulates it as a trace pattern, so that a miss is the
 * model's, not the harness's. A calibration measures its passes at constant rates
 * whatever the experiment.
 *
 * @param periodS the wave's period in seconds: k6's warm-up and window each hold whole
 * periods, so the wave is in phase in both
 * @param factor the first half's rate over the mean, between 1 and 2
 */
public record Burst(int periodS, double factor) {

	/** How long each edge of the wave takes, in milliseconds. */
	public static final int EDGE_MS = 10;

	private static final int MS_PER_S = 1000;

	private static final int HALVES = 2;

	// refuses a period k6's warm-up and window do not hold whole, and a factor that does
	// not keep both halves' rates positive and apart
	public Burst {
		if (periodS < 1 || Protocol.WARMUP_S % periodS != 0 || Protocol.DURATION_S % periodS != 0) {
			throw new IllegalArgumentException("a burst's period must divide k6's warm-up (" + Protocol.WARMUP_S
					+ " s) and window (" + Protocol.DURATION_S + " s), not " + periodS + " s");
		}
		if (!(factor > 1 && factor < HALVES)) {
			throw new IllegalArgumentException("a burst's factor must lie between 1 and 2, not " + factor);
		}
	}

	/**
	 * The first half's rate.
	 * @param meanRps the step's mean rate
	 * @return requests per second
	 */
	public double highRps(double meanRps) {
		return this.factor * meanRps;
	}

	/**
	 * The second half's rate, which keeps the mean.
	 * @param meanRps the step's mean rate
	 * @return requests per second
	 */
	public double lowRps(double meanRps) {
		return (HALVES - this.factor) * meanRps;
	}

	/**
	 * The wave as a design's trace pattern draws it, linear between its points: each half
	 * from its start to {@value #EDGE_MS} ms before its end, then its edge to the next
	 * half, as k6's stages ramp.
	 * @param meanRps the step's mean rate
	 * @param durationS the seconds the trace covers, whole halves
	 * @return the points, their times rising strictly from 0
	 * @throws IllegalArgumentException when the seconds are not whole halves
	 */
	public List<Point> trace(double meanRps, int durationS) {
		int halfMs = this.periodS * MS_PER_S / HALVES;
		if (durationS * MS_PER_S % halfMs != 0) {
			throw new IllegalArgumentException(
					"a burst's trace covers whole halves of " + halfMs + " ms, not " + durationS + " s");
		}
		List<Point> points = new ArrayList<>();
		int half = 0;
		for (int startMs = 0; startMs < durationS * MS_PER_S; startMs += halfMs) {
			double rps = rpsOfHalf(meanRps, half);
			points.add(new Point((double) startMs / MS_PER_S, rps));
			points.add(new Point((double) (startMs + halfMs - EDGE_MS) / MS_PER_S, rps));
			half++;
		}
		points.add(new Point(durationS, rpsOfHalf(meanRps, half)));
		return points;
	}

	private double rpsOfHalf(double meanRps, int half) {
		return (half % HALVES == 0) ? highRps(meanRps) : lowRps(meanRps);
	}

	/**
	 * A point of the wave.
	 *
	 * @param t seconds from the start of the run
	 * @param rps the rate there
	 */
	public record Point(double t, double rps) {

	}

}
