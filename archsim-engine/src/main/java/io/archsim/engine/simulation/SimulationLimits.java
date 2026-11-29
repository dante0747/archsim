package io.archsim.engine.simulation;

/**
 * The bounds that keep a run from using unbounded time or memory (ADR-0120): the requests
 * it may generate and the wall-clock time it may take, and two budgets that are counted
 * rather than timed, the events it may process and the calls it may have in flight at
 * once.
 *
 * @param maxRequests the most requests a run may generate
 * @param maxWallSeconds the longest a run may take, in seconds of wall-clock time
 * @param maxEvents the most events a run may process, everything one request to simulate
 * runs counted together
 * @param maxInFlight the most calls between parts a run may have in flight at once
 */
public record SimulationLimits(long maxRequests, double maxWallSeconds, long maxEvents, int maxInFlight) {

	/**
	 * The engine's own limits: two million requests and five minutes, and the budgets
	 * that follow, 200 million events and 200,000 calls in flight.
	 */
	public static final SimulationLimits DEFAULT = new SimulationLimits(2_000_000, 300.0);

	/** The events a run may process for each request its limit allows. */
	private static final long EVENTS_PER_REQUEST = 100;

	/**
	 * The events a run may process however few requests its limit allows: room for its
	 * own timers, its chunks and the loops its parts run while no request comes.
	 */
	private static final long LEAST_EVENTS = 1_000_000;

	/** The calls a run may have in flight at once. */
	private static final int MAX_CALLS_IN_FLIGHT = 200_000;

	/**
	 * Limits with the budgets that follow from the request limit: a hundred events for
	 * each request it allows, at least a million (as many as a {@code long} holds, for a
	 * limit too large to multiply), and 200,000 calls in flight.
	 * @param maxRequests the most requests a run may generate
	 * @param maxWallSeconds the longest a run may take, in seconds of wall-clock time
	 */
	public SimulationLimits(long maxRequests, double maxWallSeconds) {
		this(maxRequests, maxWallSeconds, events(maxRequests), MAX_CALLS_IN_FLIGHT);
	}

	/**
	 * Whether a run expected to generate so many requests is within the request limit. A
	 * count that is not a number is not: the comparison is written so that NaN fails it.
	 * @param expectedRequests the requests the run's workload expects to generate
	 * @return whether the run may be simulated
	 */
	public boolean allowsRequests(double expectedRequests) {
		return expectedRequests <= this.maxRequests;
	}

	// a hundred events for each request, at least a million, at most what a long holds
	private static long events(long maxRequests) {
		if (maxRequests > Long.MAX_VALUE / EVENTS_PER_REQUEST) {
			return Long.MAX_VALUE;
		}
		return Math.max(maxRequests * EVENTS_PER_REQUEST, LEAST_EVENTS);
	}

}
