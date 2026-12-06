package io.archsim.engine.sweep;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import io.archsim.model.document.Objectives;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * A sweep's knee as the CI check reads it (ADR-0119): interpolated between the steps
 * either side of it, the heaviest step where every step met the objectives, and none
 * where the lightest missed them or no step completed.
 */
class SweepTests {

	private static final Objectives P95 = new Objectives(100.0, null, null, null, null);

	@Test
	void kneeRps_aKneeBetweenSteps_isTheInterpolatedLoad() {
		// 50 ms at 100 req/s, 150 ms at 200: 100 ms is crossed halfway
		Sweep sweep = sweep(row(100, 50.0), row(200, 150.0));

		assertThat(sweep.kneeRps()).hasValueSatisfying((knee) -> assertThat(knee).isCloseTo(150, within(1e-9)));
	}

	@Test
	void kneeRps_everyStepWithinTheObjectives_isTheHeaviestStep() {
		Sweep sweep = sweep(row(100, 50.0), row(200, 80.0));

		assertThat(sweep.kneeRps()).contains(200.0);
	}

	@Test
	void kneeRps_theLightestStepMissing_isEmpty() {
		Sweep sweep = sweep(row(100, 120.0), row(200, 150.0));

		assertThat(sweep.kneeRps()).isEmpty();
	}

	@Test
	void kneeRps_noCompletedStep_isEmpty() {
		Sweep sweep = sweep(new SweepRow(100, 100.0, null, null, null, null, null, null, null, null, null, null, "d"));

		assertThat(sweep.kneeRps()).isEmpty();
	}

	private static Sweep sweep(SweepRow... rows) {
		List<SweepRow> steps = List.of(rows);
		return new Sweep(SweepAnalysis.of(steps, P95), P95, new SweepRange(100, 200),
				steps.stream().map(SweepRow::rps).toList());
	}

	// a completed step that kept up, all its requests succeeding
	private static SweepRow row(double rps, @Nullable Double p95) {
		return new SweepRow(rps, rps, rps, null, p95, p95, p95, 1.0, null, null, null, null, "d" + rps);
	}

}
