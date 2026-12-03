package io.archsim.benchmarks.comparison;

import java.util.Comparator;
import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.values.PythonValues;

/**
 * Some parts' busy cores, measured and in the model, against {@link CoresTolerance}:
 * whether every one is within it, how many loads were compared, and the part furthest
 * outside it, by how many tolerances it is off ({@link CoresTolerance#deviation}) rather
 * than by its share, so that a part a few hundredths of a core off is not the worst.
 */
public final class CoresCheck {

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private CoresCheck() {
	}

	/**
	 * The check of some parts' busy cores.
	 * @param candidates each part's busy cores at a load; one without both figures (a
	 * part the model has no node for) is left out
	 * @return {@code pass}, the loads compared ({@code rates}) and the {@code worst}
	 * part; None without a part to compare, a check not made
	 */
	public static JsonNode of(List<PartCores> candidates) {
		List<PartCores> parts = candidates.stream()
			.filter((part) -> part.measured().isNumber() && part.model().isNumber())
			.toList();
		if (parts.isEmpty()) {
			return PythonValues.none();
		}
		boolean within = parts.stream().allMatch(PartCores::within);
		long rates = parts.stream().map((part) -> part.rateRps().doubleValue()).distinct().count();
		PartCores worst = parts.stream().max(Comparator.comparingDouble(PartCores::deviation)).orElseThrow();
		ObjectNode check = NODES.objectNode().put("pass", within).put("rates", rates);
		return check.set("worst", worst.json());
	}

	/**
	 * One part's busy cores at one load.
	 *
	 * @param rateRps the load
	 * @param container the measured container
	 * @param measured its measured busy cores
	 * @param model the model's
	 */
	public record PartCores(JsonNode rateRps, String container, JsonNode measured, JsonNode model) {

		boolean within() {
			return CoresTolerance.within(this.measured.doubleValue(), this.model.doubleValue());
		}

		double deviation() {
			return CoresTolerance.deviation(this.measured.doubleValue(), this.model.doubleValue());
		}

		// the part as the check names its worst: where, both figures, the error and
		// whether it is within
		ObjectNode json() {
			ObjectNode part = NODES.objectNode().put("container", this.container);
			part.set("rateRps", this.rateRps);
			part.set("measured", this.measured);
			part.set("model", this.model);
			part.set("error", RelativeError.of(this.model, this.measured));
			return part.put("within", within());
		}

	}

}
