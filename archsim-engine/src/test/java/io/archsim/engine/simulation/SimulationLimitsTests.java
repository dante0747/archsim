package io.archsim.engine.simulation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A run's limits (ADR-0120): its request limit holds for any count asked of it, one that
 * is not a number, or has no end, over the limit too; and a request limit gives a run a
 * hundred events for each request it allows, at least a million, and 200,000 calls in
 * flight.
 */
class SimulationLimitsTests {

	private static final SimulationLimits LIMITS = new SimulationLimits(1_000, 5.0);

	@Test
	void new_aRequestLimit_allowsAHundredEventsForEachRequest() {
		assertThat(new SimulationLimits(100_000, 5.0).maxEvents()).isEqualTo(10_000_000);
	}

	@Test
	void new_aRequestLimitOfNone_allowsAMillionEventsForTheRunsOwnTimers() {
		assertThat(new SimulationLimits(0, 5.0).maxEvents()).isEqualTo(1_000_000);
	}

	@Test
	void new_aRequestLimit_allowsTwoHundredThousandCallsInFlight() {
		assertThat(LIMITS.maxInFlight()).isEqualTo(200_000);
	}

	@Test
	void new_theLargestRequestLimitAHundredTimesOfWhichALongHolds_allowsAHundredEventsForEach() {
		long largest = Long.MAX_VALUE / 100;

		assertThat(new SimulationLimits(largest, 5.0).maxEvents()).isEqualTo(largest * 100);
	}

	@Test
	void new_aRequestLimitTooLargeToMultiply_allowsAsManyEventsAsALongHolds() {
		assertThat(new SimulationLimits(Long.MAX_VALUE / 100 + 1, 5.0).maxEvents()).isEqualTo(Long.MAX_VALUE);
	}

	@Test
	void default_theEnginesOwn_isTwoMillionRequestsFiveMinutesAndTheirBudgets() {
		assertThat(SimulationLimits.DEFAULT).isEqualTo(new SimulationLimits(2_000_000, 300.0, 200_000_000, 200_000));
	}

	@Test
	void allowsRequests_aCountAtTheLimit_isTrue() {
		assertThat(LIMITS.allowsRequests(1_000.0)).isTrue();
	}

	@Test
	void allowsRequests_aCountAboveTheLimit_isFalse() {
		assertThat(LIMITS.allowsRequests(1_000.5)).isFalse();
	}

	@ParameterizedTest
	@ValueSource(doubles = { Double.NaN, Double.POSITIVE_INFINITY })
	void allowsRequests_aCountThatIsNotFinite_isFalse(double expectedRequests) {
		assertThat(LIMITS.allowsRequests(expectedRequests)).isFalse();
	}

}
