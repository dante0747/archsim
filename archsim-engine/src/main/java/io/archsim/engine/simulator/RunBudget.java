package io.archsim.engine.simulator;

import java.util.function.LongSupplier;

import io.archsim.engine.run.SimulationLimitException;
import io.archsim.engine.simulation.SimulationLimits;
import io.archsim.model.text.PythonFormat;

/**
 * What a request to simulate may spend (ADR-0120): the events everything it simulates
 * processes, a quick check's sample and the whole run after it counted together; the
 * calls between parts each simulation has in flight at once; and its wall-clock time,
 * which its sample and whole run share too. The events and the calls are counted, and
 * checked first: a run that reaches either before its time runs out stops at the same
 * point on every machine.
 */
final class RunBudget {

	/** What to change for a run past its calls in flight. */
	private static final String BOUND_WHAT_A_SLOW_PART_HOLDS = "Reduce RPS or fan-out, or bound what a slow part "
			+ "holds with timeouts, bounded queues or more capacity.";

	private final SimulationLimits limits;

	private final WallClock wallClock;

	private long spentEvents;

	/**
	 * A request's budget, nothing spent yet, its clock started now.
	 * @param limits the request's limits
	 * @param clock the wall clock, in nanoseconds, as {@link System#nanoTime()} reads it
	 */
	RunBudget(SimulationLimits limits, LongSupplier clock) {
		this.limits = limits;
		this.wallClock = new WallClock(clock, limits.maxWallSeconds());
	}

	/**
	 * Stops a simulation that has gone past its budget: its events, with those the
	 * request's earlier simulations processed, then its calls in flight, then its time.
	 * @param processed the events the simulation has processed
	 * @param callsInFlight the calls between parts it has in flight
	 * @param simulatedMs the simulated time it has reached
	 * @throws SimulationLimitException when it is past one, in words that say which
	 */
	void check(long processed, int callsInFlight, double simulatedMs) {
		if (this.spentEvents + processed > this.limits.maxEvents()) {
			throw new SimulationLimitException(
					LimitMessage.exceeded("limit of " + PythonFormat.format(this.limits.maxEvents(), ",") + " events",
							simulatedMs, LimitMessage.REDUCE_THE_LOAD));
		}
		if (callsInFlight > this.limits.maxInFlight()) {
			throw new SimulationLimitException(LimitMessage.exceeded(
					"limit of " + PythonFormat.format(this.limits.maxInFlight(), ",") + " calls in flight", simulatedMs,
					BOUND_WHAT_A_SLOW_PART_HOLDS));
		}
		this.wallClock.check(simulatedMs);
	}

	/**
	 * Counts the events a finished simulation of the request processed against the rest.
	 * @param events how many it processed
	 */
	void spend(long events) {
		this.spentEvents += events;
	}

	/**
	 * The time the request has taken so far.
	 * @return seconds
	 */
	double elapsedS() {
		return this.wallClock.elapsedS();
	}

}
