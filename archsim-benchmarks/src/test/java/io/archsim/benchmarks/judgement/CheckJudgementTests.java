package io.archsim.benchmarks.judgement;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.archsim.benchmarks.judgement.CheckJudgement.Verdicts;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ADR-0126's rule 2: the runs that newly pass a check against those that newly fail it,
 * by McNemar's exact one-sided test.
 */
class CheckJudgementTests {

	private static final Verdicts NEWLY_PASSING = new Verdicts(false, true);

	private static final Verdicts NEWLY_FAILING = new Verdicts(true, false);

	private static final Verdicts PASSING = new Verdicts(true, true);

	@Test
	void of_eachRunsVerdicts_countsTheRunsThatChanged() {
		CheckJudgement check = CheckJudgement.of("cores",
				List.of(NEWLY_PASSING, NEWLY_PASSING, NEWLY_FAILING, PASSING));

		assertThat(check.newlyPassing()).isEqualTo(2);
		assertThat(check.newlyFailing()).isEqualTo(1);
	}

	// six newly failing, none newly passing: 1/64
	@Test
	void regresses_sixRunsNewlyFailing_isARegression() {
		CheckJudgement check = new CheckJudgement("shape", 0, 6);

		assertThat(check.regressionP()).isEqualByComparingTo(new BigDecimal("0.015625"));
		assertThat(check.regresses()).isTrue();
	}

	@Test
	void improves_aCheckNewlyPassingInMostOfTheRunsThatChanged_isAnImprovement() {
		CheckJudgement check = new CheckJudgement("bottleneck", 9, 1);

		assertThat(check.improves()).isTrue();
		assertThat(check.regresses()).isFalse();
	}

	@Test
	void improves_noRunChanging_isNoImprovement() {
		CheckJudgement check = new CheckJudgement("cores", 0, 0);

		assertThat(check.improves()).isFalse();
		assertThat(check.regresses()).isFalse();
	}

}
