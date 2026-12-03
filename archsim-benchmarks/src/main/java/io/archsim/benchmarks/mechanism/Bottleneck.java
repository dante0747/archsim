package io.archsim.benchmarks.mechanism;

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.values.PythonValues;

/**
 * What bounds each side's knee: at the measured knee and at the predicted one, each
 * container's busy cores, read on the steps around the knee, over the CPUs its cpuset
 * gives it. The knee is CPU-bound at the busiest container when that share is at least
 * {@link MechanismChecks#CPU_BOUND_SHARE}; otherwise it came before any container's CPUs
 * were full, and a pool, a lock or the tail set it. The check passes when both sides
 * agree: the same container CPU-bound, or none. It sees only CPU: two knees set by
 * different things below the line agree.
 */
final class Bottleneck {

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private Bottleneck() {
	}

	/**
	 * The check of a comparison.
	 * @param comparison a run's comparison
	 * @param cpus the CPUs of each container that can bind a knee
	 * @return whether both sides agree, and each side's busiest container at its own
	 * knee; None when either knee lies below or above the ladder, or when no container
	 * with its CPUs has busy cores at either side's own knee
	 */
	static JsonNode of(JsonNode comparison, Map<String, Integer> cpus) {
		OptionalDouble measuredKnee = Knee.crossed(comparison.path("measuredKnee"));
		OptionalDouble predictedKnee = Knee.crossed(comparison.path("predictedKnee"));
		if (measuredKnee.isEmpty() || predictedKnee.isEmpty()) {
			return PythonValues.none();
		}
		Optional<Busiest> measured = Busiest.at(comparison, "measured", measuredKnee.getAsDouble(), cpus);
		Optional<Busiest> predicted = Busiest.at(comparison, "predicted", predictedKnee.getAsDouble(), cpus);
		if (measured.isEmpty() || predicted.isEmpty()) {
			return PythonValues.none();
		}
		ObjectNode check = NODES.objectNode().put("pass", measured.get().binding().equals(predicted.get().binding()));
		check.set("measured", measured.get().json());
		return check.set("predicted", predicted.get().json());
	}

	/**
	 * The busiest container at a knee.
	 *
	 * @param kneeRps the knee
	 * @param container the container
	 * @param cores its busy cores there
	 * @param cpus the CPUs its cpuset gives it
	 */
	private record Busiest(double kneeRps, String container, double cores, int cpus) {

		// the container with the largest share of its CPUs at the knee; of equal shares,
		// the first by name
		static Optional<Busiest> at(JsonNode comparison, String side, double knee, Map<String, Integer> cpus) {
			return cpus.entrySet()
				.stream()
				.flatMap((container) -> LoadCurve
					.through(comparison,
							(row) -> row.path("resources").path(container.getKey()).path(side).path("cores"))
					.linearAt(knee)
					.stream()
					.mapToObj((cores) -> new Busiest(knee, container.getKey(), cores, container.getValue())))
				.max(Comparator.comparingDouble(Busiest::share)
					.thenComparing(Busiest::container, Comparator.reverseOrder()));
		}

		double share() {
			return this.cores / this.cpus;
		}

		// the container whose CPUs bind; empty below the line
		Optional<String> binding() {
			return (share() >= MechanismChecks.CPU_BOUND_SHARE) ? Optional.of(this.container) : Optional.empty();
		}

		ObjectNode json() {
			return NODES.objectNode()
				.put(Knee.RATE, this.kneeRps)
				.put("container", this.container)
				.put("cores", this.cores)
				.put("cpus", this.cpus)
				.put("share", share())
				.put("cpuBound", binding().isPresent());
		}

	}

}
