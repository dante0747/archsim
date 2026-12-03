package io.archsim.benchmarks.mechanism;

import java.util.List;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.comparison.CoresCheck;
import io.archsim.benchmarks.comparison.CoresCheck.PartCores;
import io.archsim.benchmarks.comparison.Knees;

/**
 * Every modelled container's busy cores at every step of the ladder at or below both
 * knees, within the tolerance ({@link CoresCheck}). Past either knee the model's CPU
 * reads the knee's error, not the resource model's ({@link Knees#atOrBelowBothKnees}).
 */
final class StepCores {

	private StepCores() {
	}

	/**
	 * The check of a comparison's steps.
	 * @param comparison a run's comparison
	 * @return the check, with the container furthest outside the tolerance; None when no
	 * step at or below both knees compared a container's busy cores
	 */
	static JsonNode of(JsonNode comparison) {
		List<JsonNode> steps = Knees.atOrBelowBothKnees(comparison.path("rows").valueStream().toList(),
				comparison.path("measuredKnee"), comparison.path("predictedKnee"));
		return CoresCheck.of(steps.stream().flatMap((step) -> containerCoresAt(step).stream()).toList());
	}

	// every container the step compared, measured and predicted
	private static List<PartCores> containerCoresAt(JsonNode step) {
		return step.path("resources")
			.properties()
			.stream()
			.map((container) -> new PartCores(step.get("offeredRps"), container.getKey(),
					container.getValue().path("measured").path("cores"),
					container.getValue().path("predicted").path("cores")))
			.toList();
	}

}
