package io.archsim.benchmarks.judgement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.comparison.Knees;

/**
 * The kept runs both engine labels re-simulated, paired by experiment and calibration
 * time. A disturbed run, one that missed the objective below a load where it met it,
 * measured no limit of the stack and is left out, as every criterion leaves it out.
 */
final class PairedRuns {

	private PairedRuns() {
	}

	/**
	 * The runs both labels checked.
	 * @param before the earlier label's checks, by experiment and calibration time
	 * @param after the later label's
	 * @return the pairs, by experiment then by calibration time, and the runs left out
	 */
	static Pairing of(Map<String, Map<String, JsonNode>> before, Map<String, Map<String, JsonNode>> after) {
		List<PairedRun> runs = new ArrayList<>();
		int disturbed = 0;
		for (Map.Entry<String, Map<String, JsonNode>> experiment : new TreeMap<>(before).entrySet()) {
			for (Map.Entry<String, JsonNode> check : new TreeMap<>(experiment.getValue()).entrySet()) {
				JsonNode later = after.getOrDefault(experiment.getKey(), Map.of()).get(check.getKey());
				if (later != null && disturbed(check.getValue())) {
					disturbed++;
				}
				else if (later != null) {
					runs.add(new PairedRun(experiment.getKey(), check.getKey(), check.getValue(), later));
				}
			}
		}
		return new Pairing(runs, disturbed, checked(before) + checked(after) - 2 * (runs.size() + disturbed));
	}

	// the measured ladder is the run's own, the same under both labels
	private static boolean disturbed(JsonNode check) {
		return !Knees.disturbedSteps(check.path("comparison").path("rows").valueStream().toList()).isEmpty();
	}

	private static int checked(Map<String, Map<String, JsonNode>> label) {
		return label.values().stream().mapToInt(Map::size).sum();
	}

	/**
	 * The runs both labels checked, and those left out.
	 *
	 * @param runs the pairs, disturbed runs left out
	 * @param disturbed the runs both labels checked that were disturbed
	 * @param unpaired the runs only one of the labels checked
	 */
	record Pairing(List<PairedRun> runs, int disturbed, int unpaired) {

		// the runs copied
		Pairing {
			runs = List.copyOf(runs);
		}

	}

}
