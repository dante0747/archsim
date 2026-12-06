package io.archsim.engine.sweep;

import java.util.List;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import io.archsim.model.document.Objectives;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * A load sweep's breaking point (ADR-0119): its knee, the highest load that still meets
 * the objectives, interpolated between steps, and its saturation, where the design stops
 * keeping up or its latency jumps, at the throughput it plateaus at.
 */
class SweepAnalysisTests {

	private static final Objectives P95 = new Objectives(300.0, null, null, null, null);

	private static final Objectives TIGHT_P95 = new Objectives(100.0, null, null, null, null);

	@Test
	void of_stepsInAnyOrderSomeNotCompleted_readsTheCompletedFromTheLightest() {
		SweepAnalysis analysis = SweepAnalysis.of(
				List.of(row(300.0, 300.0, 20.0, null), row(200.0, null, null, null), row(100.0, 100.0, 10.0, null)),
				P95);

		assertThat(analysis.rows()).extracting(SweepRow::rps).containsExactly(100.0, 300.0);
	}

	@Test
	void of_noCompletedStep_saysSo() {
		SweepAnalysis analysis = SweepAnalysis.of(List.of(row(100.0, null, null, null)), P95);

		assertThat(analysis.rows()).isEmpty();
		assertThat(analysis.verdict()).isEqualTo("No completed steps yet.");
	}

	@Test
	void of_aStepThatFallsBehind_saturatesAtTheThroughputItPlateausAt() {
		// 566 handled at 575 offered, past its p95 objective, and 572 at 650: the knee
		// lies between 500 and 575, and the design saturates at the 572 it handles
		SweepAnalysis analysis = SweepAnalysis.of(List.of(row(500.0, 500.0, 30.0, null),
				row(575.0, 566.0, 110.0, "API"), row(650.0, 572.0, 900.0, "API")), TIGHT_P95);

		assertThat(analysis.knee()).extracting(Knee::rps, InstanceOfAssertFactories.DOUBLE)
			.isCloseTo(500 + 75 * 70.0 / 80, within(1e-9));
		assertThat(analysis.saturation()).isEqualTo(new Saturation(572.0, 650.0, SaturationReason.THROUGHPUT));
		assertThat(analysis.verdict())
			.isEqualTo("Holds about 566 req/s within the objectives; saturates at about 572 req/s at API.");
	}

	@Test
	void of_aStepThatCollapses_saturatesAtTheHighestThroughputBeforeIt() {
		// 198 handled at 200 req/s, and 150 at 300: the design saturates at 300, at the
		// 198 it handled before collapsing
		SweepAnalysis analysis = SweepAnalysis.of(
				List.of(row(100.0, 100.0, 10.0, null), row(200.0, 198.0, 30.0, null), row(300.0, 150.0, 900.0, "DB")),
				P95);

		assertThat(analysis.saturation()).isEqualTo(new Saturation(198.0, 300.0, SaturationReason.THROUGHPUT));
	}

	@Test
	void of_twoStepsAtOneLoad_namesTheSaturatingStepsBottleneck() {
		// two steps at 200 req/s: one keeps up at API, the next falls behind at DB
		SweepAnalysis analysis = SweepAnalysis.of(
				List.of(row(100.0, 100.0, 10.0, null), row(200.0, 199.0, 12.0, "API"), row(200.0, 150.0, 15.0, "DB")),
				P95);

		assertThat(analysis.saturation()).extracting(Saturation::step).isEqualTo(200.0);
		assertThat(analysis.saturatedAt()).isEqualTo("DB");
	}

	@Test
	void of_aLatencyThatJumps_saturatesThere() {
		SweepAnalysis analysis = SweepAnalysis.of(
				List.of(row(100.0, 100.0, 10.0, null), row(200.0, 200.0, 12.0, null), row(300.0, 300.0, 48.0, "DB")),
				P95);

		assertThat(analysis.knee()).extracting(Knee::bound).isEqualTo(Knee.Bound.ABOVE);
		assertThat(analysis.saturation()).isEqualTo(new Saturation(300.0, 300.0, SaturationReason.LATENCY));
		assertThat(analysis.verdict())
			.isEqualTo("Holds 300 req/s within the objectives; latency climbs sharply at about 300 req/s at DB.");
	}

	@Test
	void of_aStepPastTheObjectivesWithoutSaturating_holdsUpToTheKnee() {
		// 100 ms at 100 req/s and 350 at 200: the 300 ms objective is crossed at 180
		SweepAnalysis analysis = SweepAnalysis
			.of(List.of(row(100.0, 100.0, 100.0, null), row(200.0, 200.0, 350.0, "DB")), P95);

		assertThat(analysis.saturation()).isNull();
		assertThat(analysis.verdict()).isEqualTo("Holds about 180 req/s within the objectives.");
	}

	@Test
	void of_everyStepWithinTheObjectivesWithoutSaturating_suggestsAHigherRange() {
		SweepAnalysis analysis = SweepAnalysis.of(List.of(row(100.0, 100.0, 10.0, null), row(200.0, 200.0, 11.0, null)),
				P95);

		assertThat(analysis.maxWithinSlo()).extracting(SweepRow::rps).isEqualTo(200.0);
		assertThat(analysis.verdict()).isEqualTo("Holds 200 req/s within the objectives with no sign of saturation. "
				+ "Try a higher range to find the limit.");
	}

	@Test
	void of_aStepAboveTheHeaviestWithoutAResult_saysSoAndClaimsNoSaturation() {
		SweepAnalysis analysis = SweepAnalysis
			.of(List.of(row(100, 100.0, 50.0, null), row(200, 200.0, 60.0, null), row(300, null, null, null)), P95);

		assertThat(analysis.verdict())
			.isEqualTo("Holds 200 req/s within the objectives; the step above it has no result.");
	}

	@Test
	void of_stepsAboveTheHeaviestWithoutAResult_countThem() {
		SweepAnalysis analysis = SweepAnalysis
			.of(List.of(row(100, 100.0, 50.0, null), row(200, null, null, null), row(300, null, null, null)), P95);

		assertThat(analysis.verdict())
			.isEqualTo("Holds 100 req/s within the objectives; the 2 steps above it have no result.");
	}

	@Test
	void of_theLightestStepMissingTheObjectives_saysSo() {
		SweepAnalysis analysis = SweepAnalysis.of(List.of(row(1234.5, 1234.0, 320.0, "API")), P95);

		assertThat(analysis.maxWithinSlo()).isNull();
		assertThat(analysis.verdict()).isEqualTo("Misses the objectives already at 1,235 req/s, the lightest step.");
	}

	private static SweepRow row(double rps, @Nullable Double throughput, @Nullable Double p95,
			@Nullable String bottleneck) {
		return new SweepRow(rps, rps, throughput, null, p95, null, p95, 1.0, null, null, null, bottleneck, "abc");
	}

}
