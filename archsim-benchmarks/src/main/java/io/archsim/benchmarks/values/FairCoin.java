package io.archsim.benchmarks.values;

import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * The count of heads in tosses of a fair coin, exactly: the tail the sign test and
 * McNemar's exact test read, and the line under which they find more than chance. The
 * coefficients are summed as integers over a power of two, so the chance is exact at any
 * number of runs, and so is its comparison with the line.
 */
public final class FairCoin {

	/** The chance under which a test finds more than chance. */
	public static final BigDecimal SIGNIFICANCE = new BigDecimal("0.05");

	private FairCoin() {
	}

	/**
	 * The chance of at least so many heads in so many tosses of a fair coin.
	 * @param atLeast the heads
	 * @param trials the tosses
	 * @return the chance, P(X &ge; atLeast) for X ~ Binomial(trials, 1/2), exactly: 1
	 * when no heads are needed, 0 when more are needed than there are tosses
	 */
	public static BigDecimal upperTail(int atLeast, int trials) {
		BigInteger ways = BigInteger.ZERO;
		for (int heads = Math.max(atLeast, 0); heads <= trials; heads++) {
			ways = ways.add(PythonStatistics.comb(trials, heads));
		}
		// exact, since the divisor is a power of two
		return new BigDecimal(ways).divide(new BigDecimal(BigInteger.ONE.shiftLeft(trials)));
	}

	/**
	 * Whether a test's p-value is under {@link #SIGNIFICANCE}.
	 * @param chance the p-value
	 * @return whether the test finds more than chance
	 */
	public static boolean isSignificant(BigDecimal chance) {
		return chance.compareTo(SIGNIFICANCE) < 0;
	}

}
