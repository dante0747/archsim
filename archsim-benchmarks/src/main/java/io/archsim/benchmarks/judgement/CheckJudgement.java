package io.archsim.benchmarks.judgement;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Predicate;

import io.archsim.benchmarks.values.FairCoin;

/**
 * ADR-0126's rules 2 and 3 for one check over a model change's paired runs: the runs that
 * newly pass it against those that newly fail it, by McNemar's exact one-sided test. A
 * check not made counts as not passed.
 *
 * @param check the check's name
 * @param newlyPassing the runs that pass it after the change and did not before
 * @param newlyFailing the runs that passed it before the change and do not after
 */
public record CheckJudgement(String check, int newlyPassing, int newlyFailing) {

	/**
	 * Rule 2 over some runs' verdicts.
	 * @param check the check's name
	 * @param verdicts each run's verdict before and after
	 * @return the runs that changed
	 */
	static CheckJudgement of(String check, List<Verdicts> verdicts) {
		return new CheckJudgement(check, count(verdicts, Verdicts::newlyPasses), count(verdicts, Verdicts::newlyFails));
	}

	/**
	 * The one-sided p-value of the check getting worse.
	 * @return the p-value, P(X &ge; newlyFailing) for X ~ Binomial(newlyPassing +
	 * newlyFailing, 1/2)
	 */
	public BigDecimal regressionP() {
		return FairCoin.upperTail(this.newlyFailing, this.newlyPassing + this.newlyFailing);
	}

	/**
	 * The one-sided p-value of the check getting better.
	 * @return the p-value, P(X &ge; newlyPassing) for X ~ Binomial(newlyPassing +
	 * newlyFailing, 1/2)
	 */
	public BigDecimal improvementP() {
		return FairCoin.upperTail(this.newlyPassing, this.newlyPassing + this.newlyFailing);
	}

	/**
	 * Whether more runs newly fail the check than chance allows.
	 * @return whether it regresses
	 */
	public boolean regresses() {
		return FairCoin.isSignificant(regressionP());
	}

	/**
	 * Whether more runs newly pass the check than chance allows.
	 * @return whether it improves
	 */
	public boolean improves() {
		return FairCoin.isSignificant(improvementP());
	}

	private static int count(List<Verdicts> verdicts, Predicate<Verdicts> which) {
		return (int) verdicts.stream().filter(which).count();
	}

	/**
	 * A run's verdict on a check before and after a change.
	 *
	 * @param before whether it passed before
	 * @param after whether it passes after
	 */
	record Verdicts(boolean before, boolean after) {

		boolean newlyPasses() {
			return !this.before && this.after;
		}

		boolean newlyFails() {
			return this.before && !this.after;
		}

	}

}
