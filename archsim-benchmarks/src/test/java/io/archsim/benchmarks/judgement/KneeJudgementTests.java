package io.archsim.benchmarks.judgement;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.values.PythonValues;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ADR-0126's rule 1: a run's knee improves or worsens when its absolute error moves by
 * more than the simulator's seed noise, a knee leaving the ladder worsens, and the change
 * regresses by the sign test or by the median's rise.
 */
class KneeJudgementTests {

	@Test
	void of_aRunWhoseErrorFallsByMoreThanTheNoise_improves() {
		KneeJudgement knee = KneeJudgement.of(List.of(run(Checks.knee(-0.20), Checks.knee(0.05))));

		assertThat(knee.improved()).isEqualTo(1);
	}

	// 0.10 to 0.115: within the seed noise of 0.02
	@Test
	void of_aRunWhoseErrorMovesWithinTheNoise_isATie() {
		KneeJudgement knee = KneeJudgement.of(List.of(run(Checks.knee(0.10), Checks.knee(-0.115))));

		assertThat(knee.ties()).isEqualTo(1);
		assertThat(knee.improved() + knee.worsened()).isZero();
	}

	// 0.30 to 0.32 is 0.02 exactly as the files write it, a tie, though not in binary
	@Test
	void of_aRunWhoseErrorMovesByExactlyTheNoise_isATie() {
		KneeJudgement knee = KneeJudgement.of(List.of(run(Checks.knee(0.30), Checks.knee(0.32))));

		assertThat(knee.ties()).isEqualTo(1);
	}

	@Test
	void of_aKneeLeavingTheLadder_worsens() {
		KneeJudgement knee = KneeJudgement.of(List.of(run(Checks.knee(0.01), Checks.offTheLadder())));

		assertThat(knee.worsened()).isEqualTo(1);
	}

	@Test
	void of_aKneeComingOntoTheLadder_improves() {
		KneeJudgement knee = KneeJudgement.of(List.of(run(Checks.offTheLadder(), Checks.knee(0.30))));

		assertThat(knee.improved()).isEqualTo(1);
	}

	@Test
	void of_aKneeOffTheLadderUnderBothLabels_isATie() {
		KneeJudgement knee = KneeJudgement.of(List.of(run(Checks.offTheLadder(), Checks.offTheLadder())));

		assertThat(knee.ties()).isEqualTo(1);
	}

	// five runs worse, none better: 1/32, under 0.05
	@Test
	void regresses_fiveRunsWorseAndNoneBetter_isARegression() {
		KneeJudgement knee = new KneeJudgement(0, 5, 0, number(0.10), number(0.10));

		assertThat(knee.regressionP()).isEqualByComparingTo(new BigDecimal("0.03125"));
		assertThat(knee.regresses()).isTrue();
	}

	// four of four: 1/16, not under 0.05
	@Test
	void regresses_fourRunsWorse_isNotYetEvidence() {
		KneeJudgement knee = new KneeJudgement(0, 4, 0, number(0.10), number(0.10));

		assertThat(knee.regresses()).isFalse();
	}

	@Test
	void regresses_aMedianErrorRisingByMoreThanTheNoise_isARegression() {
		KneeJudgement knee = new KneeJudgement(2, 2, 10, number(0.10), number(0.125));

		assertThat(knee.regresses()).isTrue();
	}

	@Test
	void regresses_noMedianOnEitherSide_isNoRiseOfIt() {
		KneeJudgement knee = new KneeJudgement(1, 1, 0, PythonValues.none(), number(0.40));

		assertThat(knee.regresses()).isFalse();
	}

	@Test
	void of_theRunsBothLabelsCount_giveTheMedians() {
		KneeJudgement knee = KneeJudgement.of(List.of(run(Checks.knee(0.10), Checks.knee(0.20)),
				run(Checks.knee(-0.30), Checks.knee(0.10)), run(Checks.knee(0.40), Checks.offTheLadder())));

		assertThat(knee.medianBefore().doubleValue()).isEqualTo(0.2);
		assertThat(knee.medianAfter().doubleValue()).isEqualTo(0.15000000000000002);
	}

	@Test
	void improves_sixRunsBetterAndNoneWorse_isAnImprovement() {
		KneeJudgement knee = new KneeJudgement(6, 0, 0, number(0.20), number(0.10));

		assertThat(knee.improves()).isTrue();
	}

	private static PairedRun run(JsonNode before, JsonNode after) {
		return new PairedRun("pg-mixed", "2026-11-01T00:00:00Z", before, after);
	}

	private static JsonNode number(double value) {
		return PythonValues.number(value);
	}

}
