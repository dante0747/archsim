package io.archsim.engine.reporting;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.metrics.Gauge;
import io.archsim.engine.numeric.PythonRound;

/**
 * Each sized part's CPU queue, for a run that asks for it (ADR-0133): the mean number of
 * pieces of the part's CPU work waiting for a free executor over the window, under the
 * report's {@code cpuQueues} by the part's id. That section is outside the parts of the
 * report its result digest covers (ADR-0050), so the digest stays the result's own, and
 * the one a run that does not ask gets.
 */
public final class CpuQueues {

	/** The report's section that holds the parts' CPU queues. */
	public static final String SECTION = "cpuQueues";

	private static final int DIGITS = 4;

	private CpuQueues() {
	}

	/**
	 * Writes the report's {@code cpuQueues}: each part with a CPU size, by its id, and
	 * nothing else; empty where no part has a CPU size.
	 * @param report the run's report, which this changes
	 * @param run the finished run
	 */
	public static void write(ObjectNode report, SimulatedRun run) {
		ObjectNode queues = report.putObject(SECTION);
		for (JsonNode node : report.path("nodes")) {
			String id = node.path("id").stringValue();
			run.context().component(id).cpuQueue().ifPresent((queue) -> queues.put(id, mean(queue)));
		}
	}

	/**
	 * A part's mean CPU queue inside the measurement window.
	 * @param queue its CPU work waiting for a free executor, over all its instances
	 * @return the mean, rounded to 4 decimals
	 */
	static double mean(Gauge queue) {
		return PythonRound.round(queue.windowMean(), DIGITS);
	}

}
