package io.archsim.benchmarks.report;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.comparison.P95Tolerance;
import io.archsim.benchmarks.values.PythonValues;

/**
 * The proposed tier criteria (docs/validation.md, "Proposed tier thresholds") for one
 * experiment, judged over the kept runs that repeat its latest one, at least three:
 * <ol>
 * <li>the median knee error within ±25%;</li>
 * <li>at or below the measured knee, every step's p95 within a factor of two or 3 ms of
 * the measured one ({@link P95Tolerance}), in at least two thirds of the runs;</li>
 * <li>no unstable step at or below the measured knee, in at least two thirds of the runs
 * (3a), and reproduced under the same protocol on a second machine (3b).</li>
 * </ol>
 * Disturbed runs are not counted.
 */
final class Tiers {

	/** Criterion 1: the median knee error's largest magnitude. */
	static final double KNEE_TOLERANCE = 0.25;

	/** Criteria 1, 2 and 3a need at least this many runs under the same conditions. */
	static final int MIN_RUNS = 3;

	/** Criteria 2 and 3a hold in at least this share of those runs. */
	private static final double REPEAT_SHARE = 2.0 / 3;

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private static final String PASS = "pass";

	private static final String RUNS = "runs";

	private Tiers() {
	}

	/**
	 * The criteria for one experiment, from its comparison and its kept runs (the last is
	 * the one compared). The misses and unstable steps listed are the compared run's.
	 * @param comparison the latest run's {@code comparison.json}
	 * @param runs the experiment's kept runs ({@link RunHistory#of})
	 * @return each criterion, whether it passes and why, and whether all do
	 */
	static ObjectNode criteria(JsonNode comparison, List<? extends JsonNode> runs) {
		ObjectNode latest = RunHistory.checks(comparison);
		List<JsonNode> group = Repeatability.comparable(runs);
		List<JsonNode> alike = new ArrayList<>();
		group.subList(0, Math.max(group.size() - 1, 0))
			.stream()
			.filter((run) -> run.has("checks"))
			.forEach((run) -> alike.add(run.get("checks")));
		alike.add(latest);
		List<JsonNode> counted = alike.stream()
			.filter((checks) -> isEmpty(PythonValues.get(checks, "disturbed")))
			.toList();
		ObjectNode criteria = NODES.objectNode();
		criteria.set("knee", knee(comparison, counted, alike.size()));
		ObjectNode p95 = criteria.putObject("p95").put(PASS, passes(counted, "p95Pass"));
		p95.set("steps", latest.get("steps"));
		p95.set("misses", latest.get("misses"));
		p95.put(RUNS, counted.size()).put("runsPassing", passing(counted, "p95Pass"));
		ObjectNode stable = criteria.putObject("stable").put(PASS, passes(counted, "stablePass"));
		stable.set("unstable", latest.get("unstable"));
		stable.put(RUNS, counted.size()).put("runsPassing", passing(counted, "stablePass"));
		criteria.set("reproduced", reproduced(runs));
		criteria.put("all", criteria.valueStream().allMatch((criterion) -> criterion.get(PASS).booleanValue()));
		return criteria;
	}

	private static ObjectNode knee(JsonNode comparison, List<JsonNode> counted, int alike) {
		JsonNode median = PythonValues.median(counted.stream()
			.map((checks) -> checks.get("kneeError"))
			.filter((error) -> !PythonValues.isNone(error))
			.toList());
		boolean pass = counted.size() >= MIN_RUNS && !PythonValues.isNone(median)
				&& Math.abs(median.doubleValue()) <= KNEE_TOLERANCE;
		ObjectNode knee = NODES.objectNode().put(PASS, pass).set("error", median);
		return knee.put(RUNS, counted.size())
			.put("disturbedRuns", alike - counted.size())
			.set("thisRun", comparison.get("kneeError"));
	}

	// criteria 2 and 3a: enough runs, and the check held in two thirds of them
	private static boolean passes(List<JsonNode> counted, String check) {
		int need = (int) Math.ceil(REPEAT_SHARE * counted.size());
		return counted.size() >= MIN_RUNS && passing(counted, check) >= need;
	}

	private static int passing(List<JsonNode> counted, String check) {
		return (int) counted.stream().filter((checks) -> checks.get(check).booleanValue()).count();
	}

	private static ObjectNode reproduced(List<? extends JsonNode> runs) {
		JsonNode protocol = runs.isEmpty() ? PythonValues.none() : runs.getLast().get("protocol");
		List<JsonNode> same = runs.stream()
			.filter((run) -> run.get("protocol").equals(protocol))
			.map(JsonNode.class::cast)
			.toList();
		Set<JsonNode> machines = new HashSet<>();
		same.forEach((run) -> machines.add(run.get("machine")));
		ObjectNode reproduced = NODES.objectNode().put(PASS, same.size() >= 2 && machines.size() >= 2);
		return reproduced.set("protocol", protocol).put(RUNS, same.size()).put("machines", machines.size());
	}

	/**
	 * Each technology, the experiments that exercise it, and whether all of them meet the
	 * thresholds.
	 * @param met each experiment, in the page's order, and whether it meets all three
	 * @return the technologies, in the order the experiments name them
	 */
	static ArrayNode technologyStatus(Map<String, Boolean> met) {
		Map<String, List<String>> experiments = new LinkedHashMap<>();
		met.keySet()
			.forEach((experiment) -> PageTexts.standard()
				.technologies(experiment)
				.forEach((technology) -> experiments.computeIfAbsent(technology, (name) -> new ArrayList<>())
					.add(experiment)));
		ArrayNode technologies = NODES.arrayNode();
		experiments.forEach((technology, names) -> {
			ObjectNode status = technologies.addObject().put("name", technology);
			ArrayNode experimentsOf = status.putArray("experiments");
			names.forEach(experimentsOf::add);
			status.put("validated", names.stream().allMatch(met::get));
		});
		return technologies;
	}

	private static boolean isEmpty(JsonNode list) {
		return PythonValues.isNone(list) || list.isEmpty();
	}

}
