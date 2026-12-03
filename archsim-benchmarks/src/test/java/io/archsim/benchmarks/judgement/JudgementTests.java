package io.archsim.benchmarks.judgement;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.archsim.benchmarks.values.PythonValues;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * ADR-0126's verdict on a model change: a regression of the knee or of any check, else an
 * improvement only when every target it named improves.
 */
class JudgementTests {

	private static final Judgement.Runs RUNS = new Judgement.Runs(56, 9, 0);

	private static final KneeJudgement STEADY_KNEE = new KneeJudgement(1, 1, 10, PythonValues.number(0.10),
			PythonValues.number(0.10));

	private static final KneeJudgement BETTER_KNEE = new KneeJudgement(6, 0, 6, PythonValues.number(0.20),
			PythonValues.number(0.10));

	private static final CheckJudgement STEADY_CORES = new CheckJudgement("cores", 1, 1);

	private static final CheckJudgement BETTER_BOTTLENECK = new CheckJudgement("bottleneck", 9, 0);

	private static final CheckJudgement WORSE_SHAPE = new CheckJudgement("shape", 0, 6);

	private static final CheckJudgement STEADY_CALIBRATION = new CheckJudgement(Judge.CALIBRATION, 0, 0);

	@Test
	void verdict_aCheckThatRegresses_isARegression() {
		Judgement judgement = new Judgement(RUNS, BETTER_KNEE, List.of(STEADY_CORES, WORSE_SHAPE), List.of("knee"));

		assertThat(judgement.regresses()).isTrue();
		assertThat(judgement.verdict()).startsWith("regresses (shape)");
	}

	@Test
	void verdict_everyTargetImproving_isAnImprovement() {
		Judgement judgement = new Judgement(RUNS, BETTER_KNEE,
				List.of(STEADY_CORES, BETTER_BOTTLENECK, STEADY_CALIBRATION), List.of("knee", "bottleneck"));

		assertThat(judgement.improvesItsTargets()).isTrue();
		assertThat(judgement.verdict()).isEqualTo("improves its targets (knee, bottleneck) without a regression");
	}

	// the bottleneck moved, the cores it also named did not: no improvement
	@Test
	void verdict_oneTargetOfTwoImproving_isNoImprovement() {
		Judgement judgement = new Judgement(RUNS, STEADY_KNEE,
				List.of(STEADY_CORES, BETTER_BOTTLENECK, STEADY_CALIBRATION), List.of("bottleneck", "cores"));

		assertThat(judgement.improvesItsTargets()).isFalse();
		assertThat(judgement.verdict())
			.isEqualTo("no regression, but cores did not improve (rule 3): it may merge switched off");
	}

	@Test
	void verdict_noTargetNamed_cannotBeAnImprovement() {
		Judgement judgement = new Judgement(RUNS, BETTER_KNEE, List.of(STEADY_CORES, STEADY_CALIBRATION), List.of());

		assertThat(judgement.improvesItsTargets()).isFalse();
		assertThat(judgement.verdict()).contains("names no target");
	}

	// rule 2 judges the calibration too: without it the verdict says what it left out
	@Test
	void verdict_withoutTheCalibration_saysItWasNotJudged() {
		Judgement judgement = new Judgement(RUNS, BETTER_KNEE, List.of(STEADY_CORES), List.of("knee"));

		assertThat(judgement.verdict()).endsWith("; the calibration's consistency was not judged");
		assertThat(judgement.lines()).contains("calibration: not judged (judge --calibration)");
	}

	@Test
	void new_aTargetThatIsNoCheck_isRefused() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new Judgement(RUNS, STEADY_KNEE, List.of(STEADY_CORES), List.of("latency")))
			.withMessageContaining("latency");
	}

	@Test
	void lines_aJudgement_saysTheRunsEachRuleAndTheVerdict() {
		Judgement judgement = new Judgement(RUNS, BETTER_KNEE, List.of(STEADY_CORES, BETTER_BOTTLENECK),
				List.of("bottleneck"));

		assertThat(judgement.lines()).first()
			.isEqualTo("runs: 56 paired; 9 disturbed and 0 under one label only, left out");
		assertThat(judgement.lines()).anyMatch((line) -> line.startsWith("knee: 6 improved, 0 worsened, 6 ties"))
			.anyMatch((line) -> line.startsWith("bottleneck: 9 newly passing, 0 newly failing"))
			.last()
			.isEqualTo("verdict: " + judgement.verdict());
	}

}
