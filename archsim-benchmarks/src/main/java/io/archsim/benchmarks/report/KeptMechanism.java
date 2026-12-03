package io.archsim.benchmarks.report;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

import io.archsim.benchmarks.comparison.Knees;
import io.archsim.benchmarks.mechanism.MechanismChecks;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.benchmarks.results.KeptRuns;
import io.archsim.benchmarks.results.ResultFiles;

/**
 * Each experiment's checks of how its model reaches its knee ({@link MechanismChecks}),
 * from its kept runs' comparisons and environments: its latest run's, and its counted
 * runs', those not disturbed ({@link Knees#disturbedSteps}).
 *
 * @param latest each experiment's latest run's checks
 * @param counted each experiment's counted runs' checks, the latest run's among them when
 * it counts
 * @param disturbedLatest the experiments whose latest run was disturbed, which no
 * criterion counts
 */
record KeptMechanism(Map<String, JsonNode> latest, Map<String, List<JsonNode>> counted, Set<String> disturbedLatest) {

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	/**
	 * Copies the checks.
	 */
	KeptMechanism {
		latest = Map.copyOf(latest);
		disturbedLatest = Set.copyOf(disturbedLatest);
		counted = counted.entrySet()
			.stream()
			.collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, (runs) -> List.copyOf(runs.getValue())));
	}

	/**
	 * The checks of the kept runs under a results folder.
	 * @param results the results folder
	 * @return each experiment's checks; a run without a comparison has none, and one
	 * without an environment no bottleneck check
	 */
	static KeptMechanism of(Path results) {
		Map<String, JsonNode> latest = new HashMap<>();
		Map<String, List<JsonNode>> counted = new HashMap<>();
		Set<String> disturbedLatest = new HashSet<>();
		for (KeptRun run : KeptRuns.of(results)) {
			Optional<JsonNode> comparison = ResultFiles.read(run.file(KeptRun.COMPARISON));
			if (comparison.isEmpty()) {
				continue;
			}
			JsonNode checks = MechanismChecks.of(comparison.get(),
					ResultFiles.read(run.file(KeptRun.ENVIRONMENT)).orElse(NODES.objectNode()));
			boolean disturbed = disturbed(comparison.get());
			if (run.isLatest()) {
				latest.put(run.experiment(), checks);
			}
			if (run.isLatest() && disturbed) {
				disturbedLatest.add(run.experiment());
			}
			if (!disturbed) {
				counted.computeIfAbsent(run.experiment(), (experiment) -> new ArrayList<>()).add(checks);
			}
		}
		return new KeptMechanism(latest, counted, disturbedLatest);
	}

	// a run that missed the objective below a load where it met it, which measured no
	// limit of the stack
	private static boolean disturbed(JsonNode comparison) {
		return !Knees.disturbedSteps(comparison.path("rows").valueStream().toList()).isEmpty();
	}

}
