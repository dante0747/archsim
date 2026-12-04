package io.archsim.benchmarks.experiments;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Arrivals in a square wave at a step's mean rate: each period's first half above the
 * mean and its second below, its edges ten milliseconds long. k6's warm-up and window
 * hold whole periods, so the wave is in phase in both.
 */
class BurstTests {

	/** A five-second period, its first half at 1.5 times the mean. */
	private static final Burst WAVE = new Burst(5, 1.5);

	@Test
	void highRps_aMean_isTheFactorTimesIt() {
		assertThat(WAVE.highRps(100)).isEqualTo(150.0);
	}

	// the second half sends what keeps the mean
	@Test
	void lowRps_aMean_keepsTheMean() {
		assertThat(WAVE.lowRps(100)).isEqualTo(50.0);
	}

	@Test
	void burst_aPeriodTheWindowsDoNotHoldWhole_isRefused() {
		assertThatIllegalArgumentException().isThrownBy(() -> new Burst(4, 1.5))
			.withMessage("a burst's period must divide k6's warm-up (5 s) and window (20 s), not 4 s");
	}

	// at 1 there is no burst; at 2 the second half sends nothing
	@ParameterizedTest
	@ValueSource(doubles = { 1.0, 2.0, 0.5, 2.5, Double.NaN })
	void burst_aFactorOutsideOneToTwo_isRefused(double factor) {
		assertThatIllegalArgumentException().isThrownBy(() -> new Burst(5, factor))
			.withMessage("a burst's factor must lie between 1 and 2, not " + factor);
	}

	// the engine would refuse a trace whose last half outlasts the run, far from here
	@Test
	void trace_secondsThatAreNotWholeHalves_isRefused() {
		assertThatIllegalArgumentException().isThrownBy(() -> WAVE.trace(100, 11))
			.withMessage("a burst's trace covers whole halves of 2500 ms, not 11 s");
	}

	// each half from its start to just before its edge, then the edge to the next half
	@Test
	void trace_theWarmUpAndTheWindow_isTheWaveHalfByHalf() {
		List<Burst.Point> points = WAVE.trace(100, 25);

		assertThat(points.subList(0, 5)).containsExactly(new Burst.Point(0.0, 150.0), new Burst.Point(2.49, 150.0),
				new Burst.Point(2.5, 50.0), new Burst.Point(4.99, 50.0), new Burst.Point(5.0, 150.0));
		assertThat(points).hasSize(21).last().isEqualTo(new Burst.Point(25.0, 150.0));
	}

}
