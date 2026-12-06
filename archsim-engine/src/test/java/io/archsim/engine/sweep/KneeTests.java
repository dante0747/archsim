package io.archsim.engine.sweep;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import io.archsim.model.document.Objectives;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

/**
 * A sweep's knee (ADR-0119): the highest load that meets the objectives, interpolated
 * between the last step that meets them, with every lighter step, and the first that does
 * not, at the lowest crossing of the objectives that step misses; below the sweep when
 * its lightest step misses them, above it when every step meets them.
 */
class KneeTests {

	private static final Objectives P95 = new Objectives(100.0, null, null, null, null);

	private static final Objectives P99 = new Objectives(null, 200.0, null, null, null);

	private static final Objectives AVAILABILITY = new Objectives(null, null, 0.99, null, null);

	private static final Objectives NO_AVAILABILITY = new Objectives(null, null, 0.0, null, null);

	private static final Objectives MESSAGE_AGE = new Objectives(null, null, null, null, 1000.0);

	private static final Objectives P95_AND_AVAILABILITY = new Objectives(100.0, null, 0.99, null, null);

	private static final double EXACT = 1e-9;

	@Test
	void of_aStepThatMissesTheP95_isWhereThePercentileCrossesTheObjective() {
		// 50 ms at 100 req/s, 150 ms at 200: 100 ms is crossed halfway
		Knee knee = Knee.of(List.of(row(100, 50.0, 60.0, 1.0), row(200, 150.0, 180.0, 1.0)), P95);

		assertThat(knee.rps()).isCloseTo(150, within(EXACT));
		assertThat(knee.bound()).isEqualTo(Knee.Bound.INTERPOLATED);
		assertThat(knee.met()).isEqualTo(100);
		assertThat(knee.missed()).isEqualTo(200);
	}

	@Test
	void of_aStepThatMissesTheP99_isWhereThatPercentileCrossesItsObjective() {
		// 120 ms at 100 req/s, 280 ms at 200: 200 ms is crossed halfway
		Knee knee = Knee.of(List.of(row(100, 50.0, 120.0, 1.0), row(200, 90.0, 280.0, 1.0)), P99);

		assertThat(knee.rps()).isCloseTo(150, within(EXACT));
	}

	@Test
	void of_aStepThatMissesTheAvailability_isWhereTheSuccessRateCrossesIt() {
		// every request succeeds at 100 req/s and 95% at 200: 99% is crossed a fifth
		// of the way
		Knee knee = Knee.of(List.of(row(100, 50.0, 60.0, 1.0), row(200, 60.0, 70.0, 0.95)), AVAILABILITY);

		assertThat(knee.rps()).isCloseTo(120, within(EXACT));
	}

	@Test
	void of_aStepThatMissesTwoObjectives_isAtTheLowerCrossing() {
		Knee knee = Knee.of(List.of(row(100, 50.0, 60.0, 1.0), row(200, 150.0, 180.0, 0.95)), P95_AND_AVAILABILITY);

		assertThat(knee.rps()).isCloseTo(120, within(EXACT));
	}

	@Test
	void of_aMissedStepWithoutItsPercentile_isAtTheLastStepThatMet() {
		Knee knee = Knee.of(List.of(row(100, 50.0, 60.0, 1.0), row(200, null, null, 0.0)), P95);

		assertThat(knee.rps()).isEqualTo(100);
	}

	@Test
	void of_aLightestStepThatMisses_isBelowTheSweep() {
		Knee knee = Knee.of(List.of(row(200, 150.0, 180.0, 1.0), row(100, 120.0, 140.0, 1.0)), P95);

		assertThat(knee.rps()).isNull();
		assertThat(knee.bound()).isEqualTo(Knee.Bound.BELOW);
		assertThat(knee.met()).isNull();
		assertThat(knee.missed()).isEqualTo(100);
	}

	@Test
	void of_everyStepMeetingTheObjectives_isAboveTheSweep() {
		Knee knee = Knee.of(List.of(row(100, 50.0, 60.0, 1.0), row(200, 80.0, 90.0, 1.0)), P95);

		assertThat(knee.rps()).isNull();
		assertThat(knee.bound()).isEqualTo(Knee.Bound.ABOVE);
		assertThat(knee.met()).isEqualTo(200);
		assertThat(knee.missed()).isNull();
	}

	@Test
	void of_aStepWhoseRequestsLoseMessages_isWhereTheAvailabilityCrossesIt() {
		// every request succeeds at both loads, and 5% lose their message at 200 req/s:
		// 99% is crossed a fifth of the way
		Knee knee = Knee.of(List.of(queued(100, 1.0, 500.0), queued(200, 0.95, 500.0)), AVAILABILITY);

		assertThat(knee.rps()).isCloseTo(120, within(EXACT));
	}

	@Test
	void of_aStepWhoseMessagesWaitTooLong_isWhereTheMessageAgeCrossesItsObjective() {
		// 500 ms at 100 req/s, 1,500 ms at 200: 1,000 ms is crossed halfway
		Knee knee = Knee.of(List.of(queued(100, 1.0, 500.0), queued(200, 1.0, 1500.0)), MESSAGE_AGE);

		assertThat(knee.rps()).isCloseTo(150, within(EXACT));
		assertThat(knee.bound()).isEqualTo(Knee.Bound.INTERPOLATED);
	}

	@Test
	void of_aStepWhoseQueueProcessedNoMessage_isAtTheLastStepThatMetTheMessageAge() {
		Knee knee = Knee.of(List.of(queued(100, 1.0, 500.0), queued(200, 1.0, null)), MESSAGE_AGE);

		assertThat(knee.rps()).isEqualTo(100);
		assertThat(knee.missed()).isEqualTo(200);
	}

	@Test
	void of_aMissedStepWithoutASuccessRate_readsItAsNoRequestServed() {
		// every request succeeds at 100 req/s and none is answered at 200: 99% is
		// crossed a hundredth of the way
		Knee knee = Knee.of(List.of(row(100, 50.0, 60.0, 1.0), unanswered(200)), AVAILABILITY);

		assertThat(knee.rps()).isCloseTo(101, within(EXACT));
	}

	@Test
	void of_aMissedStepWithoutASuccessRateUnderAnAvailabilityOf0_isNotCrossedThere() {
		// the step misses for want of a success rate, and no request served still
		// meets 0%
		Knee knee = Knee.of(List.of(row(100, 50.0, 60.0, 1.0), unanswered(200)), NO_AVAILABILITY);

		assertThat(knee.rps()).isEqualTo(100);
		assertThat(knee.missed()).isEqualTo(200);
	}

	@Test
	void of_aStepThatMeetsAboveOneThatMissed_endsAtTheFirstMiss() {
		Knee knee = Knee.of(List.of(row(100, 50.0, 60.0, 1.0), row(200, 150.0, 180.0, 1.0), row(300, 90.0, 95.0, 1.0)),
				P95);

		assertThat(knee.rps()).isCloseTo(150, within(EXACT));
		assertThat(knee.missed()).isEqualTo(200);
	}

	@Test
	void of_noCompletedStep_isRefused() {
		List<SweepRow> steps = List
			.of(new SweepRow(100, 100.0, null, null, null, null, null, null, null, null, null, null, "d"));

		assertThatIllegalArgumentException().isThrownBy(() -> Knee.of(steps, P95)).withMessageContaining("completed");
	}

	@Test
	void new_anInterpolatedKneeWithoutItsLoad_isRefused() {
		assertThatIllegalArgumentException().isThrownBy(() -> new Knee(null, Knee.Bound.INTERPOLATED, 100.0, 200.0));
	}

	@Test
	void new_aKneeBelowTheSweepWithALoad_isRefused() {
		assertThatIllegalArgumentException().isThrownBy(() -> new Knee(150.0, Knee.Bound.BELOW, null, 100.0));
	}

	@Test
	void new_aKneeAboveTheSweepWithoutItsHeaviestStep_isRefused() {
		assertThatIllegalArgumentException().isThrownBy(() -> new Knee(null, Knee.Bound.ABOVE, null, null));
	}

	// a completed step at a load, its offered load and throughput the load
	private static SweepRow row(double rps, @Nullable Double p95, @Nullable Double p99, double successRate) {
		return new SweepRow(rps, rps, rps * successRate, null, p95, p99, p95, successRate, null, null, null, null,
				"d" + rps);
	}

	// a completed step at a load that answered no request, so it has no success rate
	private static SweepRow unanswered(double rps) {
		return new SweepRow(rps, 0.0, 0.0, null, null, null, null, null, null, null, null, null, "d" + rps);
	}

	// a completed step of a design with a queue, every request succeeding within 50 ms,
	// the share that lost no message its availability
	private static SweepRow queued(double rps, double availability, @Nullable Double messageAgeP95) {
		long lost = StrictMath.round(rps * (1 - availability));
		return new SweepRow(rps, rps, rps, null, 50.0, 60.0, 50.0, 1.0, lost, availability, messageAgeP95, null,
				"d" + rps);
	}

}
