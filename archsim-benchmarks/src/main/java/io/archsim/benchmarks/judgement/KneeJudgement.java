package io.archsim.benchmarks.judgement;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.values.FairCoin;
import io.archsim.benchmarks.values.PythonValues;

/**
 * ADR-0126's rule 1 over a model change's paired runs. A run's knee improves when its
 * absolute error falls by more than {@link #NOISE}, worsens when it rises by more, and is
 * a tie otherwise, the difference taken in decimal as the files write the errors (0.30 to
 * 0.32 is a tie); a knee leaving the ladder worsens and one coming onto it improves. The
 * change regresses when P(X &ge; worsened) &lt; 0.05 for X ~ Binomial(improved +
 * worsened, 1/2), ties dropped, or when the median absolute error over the runs both
 * labels count rises by more than the noise.
 *
 * @param improved the runs whose knee improved
 * @param worsened the runs whose knee worsened
 * @param ties the other runs
 * @param medianBefore the median absolute knee error before the change over the runs both
 * labels count, as {@link PythonValues#median} finds it; None when there are none
 * @param medianAfter the same after it
 */
public record KneeJudgement(int improved, int worsened, int ties, JsonNode medianBefore, JsonNode medianAfter) {

	/**
	 * The simulator's own noise on a knee, fixed: about the 90th percentile of the
	 * predicted knee's spread across its ten seeds over the committed runs (ADR-0126).
	 */
	public static final BigDecimal NOISE = new BigDecimal("0.02");

	private static final String ERROR = "/comparison/kneeError";

	/**
	 * Rule 1 over some runs.
	 * @param runs the paired runs
	 * @return how their knees moved
	 */
	static KneeJudgement of(List<PairedRun> runs) {
		List<Move> moves = runs.stream().map((run) -> Move.of(error(run.before()), error(run.after()))).toList();
		List<PairedRun> counted = runs.stream()
			.filter((run) -> error(run.before()) != null && error(run.after()) != null)
			.toList();
		return new KneeJudgement(count(moves, Move.BETTER), count(moves, Move.WORSE), count(moves, Move.SAME),
				median(counted, PairedRun::before), median(counted, PairedRun::after));
	}

	/**
	 * The one-sided p-value of the knee worsening.
	 * @return the p-value, P(X &ge; worsened) for X ~ Binomial(improved + worsened, 1/2)
	 */
	public BigDecimal regressionP() {
		return FairCoin.upperTail(this.worsened, this.improved + this.worsened);
	}

	/**
	 * The one-sided p-value of the knee improving.
	 * @return the p-value, P(X &ge; improved) for X ~ Binomial(improved + worsened, 1/2)
	 */
	public BigDecimal improvementP() {
		return FairCoin.upperTail(this.improved, this.improved + this.worsened);
	}

	/**
	 * Whether the change makes the knee worse: by the sign test, or by the median's rise.
	 * @return whether it regresses
	 */
	public boolean regresses() {
		return FairCoin.isSignificant(regressionP()) || medianRisesBeyondTheNoise();
	}

	/**
	 * Whether the change makes the knee better, by the sign test.
	 * @return whether it improves
	 */
	public boolean improves() {
		return FairCoin.isSignificant(improvementP());
	}

	// no rise without a median on both sides
	private boolean medianRisesBeyondTheNoise() {
		if (!this.medianBefore.isNumber() || !this.medianAfter.isNumber()) {
			return false;
		}
		return decimal(this.medianAfter).subtract(decimal(this.medianBefore)).compareTo(NOISE) > 0;
	}

	// a check's absolute knee error as its file writes it; null for a knee below or above
	// the ladder
	private static @Nullable BigDecimal error(JsonNode check) {
		JsonNode error = check.at(ERROR);
		return error.isNumber() ? decimal(error).abs() : null;
	}

	private static BigDecimal decimal(JsonNode number) {
		return BigDecimal.valueOf(number.doubleValue());
	}

	private static int count(List<Move> moves, Move move) {
		return (int) moves.stream().filter(move::equals).count();
	}

	private static JsonNode median(List<PairedRun> runs, Function<PairedRun, JsonNode> side) {
		return PythonValues.median(runs.stream().map((run) -> PythonValues.abs(side.apply(run).at(ERROR))).toList());
	}

	/**
	 * How a run's knee moved.
	 */
	private enum Move {

		/** Its error fell by more than the noise, or its knee came onto the ladder. */
		BETTER,

		/** Its error rose by more than the noise, or its knee left the ladder. */
		WORSE,

		/** Neither. */
		SAME;

		static Move of(@Nullable BigDecimal before, @Nullable BigDecimal after) {
			if (before == null && after == null) {
				return SAME;
			}
			if (before == null || after == null) {
				return (after != null) ? BETTER : WORSE;
			}
			BigDecimal change = after.subtract(before);
			if (change.compareTo(NOISE.negate()) < 0) {
				return BETTER;
			}
			return (change.compareTo(NOISE) > 0) ? WORSE : SAME;
		}

	}

}
