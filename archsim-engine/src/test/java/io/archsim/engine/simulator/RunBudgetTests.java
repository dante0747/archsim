package io.archsim.engine.simulator;

import org.junit.jupiter.api.Test;

import io.archsim.engine.run.SimulationLimitException;
import io.archsim.engine.simulation.SimulationLimits;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * A request's budget (ADR-0120): a simulation exactly at its event limit or its limit of
 * calls in flight goes on, one past either is stopped in words that name it, the events
 * first, and the events an earlier simulation of the request processed count against the
 * limit.
 */
class RunBudgetTests {

	/** A thousand events and ten calls in flight, with no end to the time. */
	private static final SimulationLimits LIMITS = new SimulationLimits(2_000_000, Double.POSITIVE_INFINITY, 1_000, 10);

	private final RunBudget budget = new RunBudget(LIMITS, () -> 0L);

	@Test
	void check_exactlyAtItsEventLimit_letsTheRunGoOn() {
		assertThatNoException().isThrownBy(() -> this.budget.check(1_000, 0, 0));
	}

	@Test
	void check_onePastItsEventLimit_isStoppedInWordsThatNameIt() {
		assertThatExceptionOfType(SimulationLimitException.class).isThrownBy(() -> this.budget.check(1_001, 0, 2_500))
			.withMessage("Simulation exceeded the limit of 1,000 events at simulated time 2.5 s. "
					+ "Reduce RPS, duration, fan-out or model size.");
	}

	@Test
	void check_eventsAnEarlierSimulationSpent_countAgainstTheLimit() {
		this.budget.spend(600);

		assertThatExceptionOfType(SimulationLimitException.class).isThrownBy(() -> this.budget.check(401, 0, 0))
			.withMessageStartingWith("Simulation exceeded the limit of 1,000 events");
	}

	@Test
	void check_pastBothBudgets_namesTheEvents() {
		assertThatExceptionOfType(SimulationLimitException.class).isThrownBy(() -> this.budget.check(1_001, 11, 0))
			.withMessageStartingWith("Simulation exceeded the limit of 1,000 events");
	}

	@Test
	void check_exactlyAtItsLimitOfCallsInFlight_letsTheRunGoOn() {
		assertThatNoException().isThrownBy(() -> this.budget.check(0, 10, 0));
	}

	@Test
	void check_onePastItsLimitOfCallsInFlight_isStoppedInWordsThatNameIt() {
		assertThatExceptionOfType(SimulationLimitException.class).isThrownBy(() -> this.budget.check(0, 11, 2_500))
			.withMessage("Simulation exceeded the limit of 10 calls in flight at simulated time 2.5 s. "
					+ "Reduce RPS or fan-out, or bound what a slow part holds with timeouts, bounded queues or "
					+ "more capacity.");
	}

}
