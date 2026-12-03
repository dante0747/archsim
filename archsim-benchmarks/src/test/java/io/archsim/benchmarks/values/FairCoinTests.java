package io.archsim.benchmarks.values;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The upper tail of a fair coin's count of heads, exactly: the one-sided p-value of the
 * sign test and of McNemar's exact test.
 */
class FairCoinTests {

	@Test
	void upperTail_everyTrialAHead_isOneOverTwoToTheTrials() {
		assertThat(FairCoin.upperTail(5, 5)).isEqualByComparingTo(new BigDecimal("0.03125"));
	}

	// C(5,4) + C(5,5) = 6 of 32
	@Test
	void upperTail_allButOne_countsBothOutcomes() {
		assertThat(FairCoin.upperTail(4, 5)).isEqualByComparingTo(new BigDecimal("0.1875"));
	}

	// 1 + 16 of 65,536: the host machine's refit, 15 runs of 16 newly failing
	@Test
	void upperTail_fifteenOfSixteen_isSeventeenOverTheOutcomes() {
		assertThat(FairCoin.upperTail(15, 16)).isEqualByComparingTo(new BigDecimal(17).divide(new BigDecimal(65536)));
	}

	// 109 trials, as many as there are kept runs: exactly a half at the middle
	@Test
	void upperTail_theMiddleOfAnOddNumber_isExactlyAHalf() {
		assertThat(FairCoin.upperTail(55, 109)).isEqualByComparingTo(new BigDecimal("0.5"));
	}

	@Test
	void upperTail_atLeastNone_isCertain() {
		assertThat(FairCoin.upperTail(0, 3)).isEqualByComparingTo(BigDecimal.ONE);
	}

	// no run changed: nothing counts against chance
	@Test
	void upperTail_noTrials_isCertain() {
		assertThat(FairCoin.upperTail(0, 0)).isEqualByComparingTo(BigDecimal.ONE);
	}

	@Test
	void upperTail_moreHeadsThanTrials_isImpossible() {
		assertThat(FairCoin.upperTail(4, 3)).isEqualByComparingTo(BigDecimal.ZERO);
	}

	@Test
	void isSignificant_aChanceUnderTheLine_findsMoreThanChance() {
		assertThat(FairCoin.isSignificant(new BigDecimal("0.049"))).isTrue();
	}

	@Test
	void isSignificant_aChanceOnTheLine_doesNot() {
		assertThat(FairCoin.isSignificant(new BigDecimal("0.05"))).isFalse();
	}

}
