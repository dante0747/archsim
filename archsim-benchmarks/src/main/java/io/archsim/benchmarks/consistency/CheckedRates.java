package io.archsim.benchmarks.consistency;

import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.experiments.Experiment;
import io.archsim.benchmarks.parallel.InParallel;

/**
 * Every rate of a calibration staircase, measured and simulated: the model is simulated
 * once at each rate, the rates in parallel.
 */
final class CheckedRates {

	private CheckedRates() {
	}

	/**
	 * The staircase's rates against the model.
	 * @param model the experiment's model at a load
	 * @param experiment the experiment
	 * @param calibration its {@code calibration.json}, with a staircase
	 * @return each rate's figures against the model's ({@link RateComparison#of}), in
	 * load order
	 */
	static List<ObjectNode> of(ModelAtRate model, Experiment experiment, JsonNode calibration) {
		JsonNode inputs = calibration.get("inputs");
		return InParallel.map(StaircaseRates.of(calibration.get("staircase")),
				(rate) -> RateComparison.of(rate, model.simulate(experiment, inputs, rate.rateRps())));
	}

}
