package io.archsim.benchmarks.consistency;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.experiments.Experiment;

/**
 * An experiment's model at one load, simulated over a calibration pass's window.
 */
@FunctionalInterface
interface ModelAtRate {

	/**
	 * The simulation's summary
	 * ({@link io.archsim.benchmarks.designs.Simulations#simulate}).
	 * @param experiment the experiment
	 * @param inputs the model inputs its calibration recorded
	 * @param rateRps the offered load
	 * @return its latency, success, throughput and each node's resources
	 */
	ObjectNode simulate(Experiment experiment, JsonNode inputs, JsonNode rateRps);

}
