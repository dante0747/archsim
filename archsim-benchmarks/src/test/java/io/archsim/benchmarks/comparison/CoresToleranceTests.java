package io.archsim.benchmarks.comparison;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Busy cores predicted within a quarter of the measured ones or a tenth of a core,
 * whichever is wider: a small part's error is a few hundredths of a core, a busy part's a
 * share of what it does.
 */
class CoresToleranceTests {

	@Test
	void within_aBusyPartAQuarterHigh_isWithin() {
		assertThat(CoresTolerance.within(1.0, 1.25)).isTrue();
	}

	// java-mixed's service at 5,100 req/s: 2.00 predicted, 1.40 measured
	@Test
	void within_aBusyPartMoreThanAQuarterHigh_isNotWithin() {
		assertThat(CoresTolerance.within(1.40, 2.00)).isFalse();
	}

	// cache-aside's Redis at 5,450 req/s: half as busy again, by less than a tenth of a
	// core
	@Test
	void within_aSmallPartLessThanATenthOfACoreOff_isWithin() {
		assertThat(CoresTolerance.within(0.18, 0.27)).isTrue();
	}

	@Test
	void within_aPartLowByMoreThanAQuarter_isNotWithin() {
		assertThat(CoresTolerance.within(0.80, 0.50)).isFalse();
	}

	@Test
	void deviation_aBusyPartOffByTwiceItsTolerance_isTwo() {
		assertThat(CoresTolerance.deviation(1.0, 1.5)).isCloseTo(2.0, within(1e-9));
	}

	// the tenth of a core is the tolerance below 0.4 cores measured
	@Test
	void deviation_aSmallPartOffByATwentiethOfACore_isAHalf() {
		assertThat(CoresTolerance.deviation(0.2, 0.15)).isCloseTo(0.5, within(1e-9));
	}

}
