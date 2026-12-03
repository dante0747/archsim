package io.archsim.benchmarks.mechanism;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.docker.Cpusets;
import io.archsim.benchmarks.docker.Stacks;
import io.archsim.benchmarks.experiments.Experiments;

/**
 * A run's three checks of how its model reaches its knee (ADR-0126), beside the knee's
 * error and criterion 2, which judge where: each modelled container's busy cores at every
 * step up to both knees ({@link #CORES}), the latency curve's shape at equal shares of
 * each side's own knee ({@link #SHAPE}), and what bounds each side's knee
 * ({@link #BOTTLENECK}). Each is None where the run cannot make it, and a check not made
 * never passes.
 */
public final class MechanismChecks {

	/** The busy-cores check's name. */
	public static final String CORES = "cores";

	/** The shape check's name. */
	public static final String SHAPE = "shape";

	/** The bottleneck check's name. */
	public static final String BOTTLENECK = "bottleneck";

	/** The checks' names, in the order the pages show them. */
	public static final List<String> NAMES = List.of(CORES, SHAPE, BOTTLENECK);

	/** The shares of each side's own knee the shape check compares the p95 at. */
	public static final List<Double> SHARES = List.of(0.5, 0.75, 0.9);

	/**
	 * The share of its CPUs from which a container's CPU binds a knee: the engine's own
	 * line for a hot resource ({@code Classification.HOT}).
	 */
	public static final double CPU_BOUND_SHARE = 0.85;

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private MechanismChecks() {
	}

	/**
	 * A run's checks.
	 * @param comparison its {@code comparison.json}, or a development check's
	 * {@code comparison}: each names its experiment
	 * @param environment its {@code environment.json}; None, or an empty object, when it
	 * has none
	 * @return each check by name, None where the run cannot make it
	 */
	public static ObjectNode of(JsonNode comparison, JsonNode environment) {
		ObjectNode checks = NODES.objectNode();
		NAMES.forEach((name) -> checks.set(name, check(name, comparison, environment)));
		return checks;
	}

	/**
	 * One of a run's checks.
	 * @param name the check's name ({@link #NAMES})
	 * @param comparison the run's comparison, as for {@link #of}
	 * @param environment its {@code environment.json}, as for {@link #of}
	 * @return the check, None where the run cannot make it
	 * @throws IllegalArgumentException for a name that is no check
	 */
	public static JsonNode check(String name, JsonNode comparison, JsonNode environment) {
		return switch (name) {
			case CORES -> StepCores.of(comparison);
			case SHAPE -> LatencyShape.of(comparison);
			case BOTTLENECK -> Bottleneck.of(comparison, bounding(comparison, environment));
			default -> throw new IllegalArgumentException("no check '" + name + "' (one of " + NAMES + ")");
		};
	}

	/**
	 * Whether a check passed.
	 * @param check a check, or None where it could not be made
	 * @return whether it was made and passed
	 */
	public static boolean passes(JsonNode check) {
		return check.isObject() && check.get("pass").booleanValue();
	}

	// the containers that can bind a knee: those whose cpusets the run recorded, less
	// those behind a queue, which no request waits for (as the baselines leave them out);
	// the cpusets compose.yaml declares today are not the run's, so none are assumed
	private static Map<String, Integer> bounding(JsonNode comparison, JsonNode environment) {
		Map<String, Integer> cpus = new TreeMap<>(Cpusets.recorded(environment));
		String stack = Experiments.standard().get(comparison.get("experiment").stringValue()).stack();
		Stacks.standard().behindQueue(stack).forEach(cpus::remove);
		return cpus;
	}

}
