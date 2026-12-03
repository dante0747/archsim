package io.archsim.benchmarks.report;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.comparison.P95Tolerance;
import io.archsim.benchmarks.mechanism.MechanismChecks;
import io.archsim.benchmarks.values.PythonValues;
import io.archsim.model.text.PythonFormat;

/**
 * The validation page's {@code mechanism} block (ADR-0126): each experiment's latest
 * run's checks of how its model reaches its knee ({@link MechanismChecks}), and how many
 * of its counted runs pass each.
 */
final class MechanismBlock {

	/** Each check's title on both pages, by its name ({@link MechanismChecks#NAMES}). */
	private static final Map<String, String> CHECK_TITLES = Map.of(MechanismChecks.CORES,
			"Busy cores within " + CheckCells.coresTolerance() + " at every step up to both knees",
			MechanismChecks.SHAPE, "p95 within " + CheckCells.p95Tolerance() + " at " + shares() + " of each knee",
			MechanismChecks.BOTTLENECK, "Same container CPU-bound at both knees, or none");

	/**
	 * What a check's cell on this page shows beside its verdict, where its title does not
	 * say.
	 */
	private static final Map<String, String> CELL_DETAILS = Map.of(MechanismChecks.BOTTLENECK,
			": the busiest container's share of its CPUs, stack / model");

	private static final List<String> TITLES = titles();

	private static final String CELLS = " | ";

	private static final String WITHIN = "within";

	private static final String CONTAINER = "container";

	private MechanismBlock() {
	}

	/**
	 * The block of the latest runs under a results folder.
	 * @param comparisons the latest runs' comparisons, in the page's order
	 * @param sources the results, where each run's comparison and environment are
	 * @return the block; that there are no results yet when there are none
	 */
	static String of(List<JsonNode> comparisons, ReportSources sources) {
		if (comparisons.isEmpty()) {
			return ValidationPage.NO_RESULTS;
		}
		return of(comparisons, ValidationPage.samples(comparisons, sources), KeptMechanism.of(sources.results()));
	}

	/**
	 * The block of some runs.
	 * @param comparisons the latest runs' comparisons, in the page's order
	 * @param samples each experiment's sample label
	 * @param kept each experiment's checks
	 * @return the table and its note
	 */
	static String of(List<JsonNode> comparisons, Map<String, String> samples, KeptMechanism kept) {
		List<String> lines = new ArrayList<>();
		lines.add("| " + String.join(CELLS, TITLES) + " |");
		lines.add("|" + " --- |".repeat(TITLES.size()));
		for (JsonNode comparison : comparisons) {
			String experiment = comparison.get("experiment").stringValue();
			lines.add(row(experiment, samples.getOrDefault(experiment, ""), kept));
		}
		lines.add("");
		lines.add(note());
		return String.join("\n", lines);
	}

	private static String row(String experiment, String sample, KeptMechanism kept) {
		String lead = "| [" + experiment + "](#" + experiment + ") | "
				+ SummaryBlocks.SAMPLE_TEXT.getOrDefault(sample, sample) + CELLS;
		JsonNode checks = kept.latest().get(experiment);
		if (checks == null) {
			return lead + "- | - | - | - |";
		}
		String counted = counts(kept.counted().getOrDefault(experiment, List.of()));
		if (kept.disturbedLatest().contains(experiment)) {
			counted += "; the latest run is disturbed and not counted";
		}
		return lead + CheckCells.cores(checks.path(MechanismChecks.CORES)) + CELLS
				+ shape(checks.path(MechanismChecks.SHAPE)) + CELLS
				+ bottleneck(checks.path(MechanismChecks.BOTTLENECK)) + CELLS + counted + " |";
	}

	// yes (3 shares), or the share furthest outside the tolerance: no: at 0.9 of each
	// knee, 0.29 of the measured
	private static String shape(JsonNode shape) {
		if (!shape.isObject()) {
			return Figures.NONE;
		}
		if (shape.get("pass").booleanValue()) {
			int judged = shape.get("judged").intValue();
			return "yes (" + judged + ((judged == 1) ? " share)" : " shares)");
		}
		JsonNode worst = shape.get("shares")
			.valueStream()
			.filter((share) -> share.path(WITHIN).isBoolean() && !share.get(WITHIN).booleanValue())
			.max(Comparator.comparingDouble((share) -> P95Tolerance.factor(share.get("measuredP95").doubleValue(),
					share.get("predictedP95").doubleValue())))
			.orElseThrow();
		return "no: at " + PythonFormat.format(worst.get("share").doubleValue(), "g") + " of each knee, "
				+ CheckCells.againstTheMeasured(worst.get("ratio"));
	}

	// yes: Node.js service at 90% / 94%, or with a different container busiest on each
	// side: no: PostgreSQL at 90% / Spring Boot service at 98%
	private static String bottleneck(JsonNode bottleneck) {
		if (!bottleneck.isObject()) {
			return Figures.NONE;
		}
		JsonNode stack = bottleneck.get("measured");
		JsonNode model = bottleneck.get("predicted");
		String modelSide = stack.get(CONTAINER).equals(model.get(CONTAINER)) ? Figures.magnitude(model.get("share"))
				: side(model);
		return CheckCells.verdict(bottleneck.get("pass").booleanValue()) + ": " + side(stack) + " / " + modelSide;
	}

	private static String side(JsonNode side) {
		return PageTexts.standard().part(side.get(CONTAINER).stringValue()) + " at "
				+ Figures.magnitude(side.get("share"));
	}

	// 6 of 14, 8 of 14, 13 of 13: each check's passing runs of those that could make it
	private static String counts(List<JsonNode> runs) {
		return MechanismChecks.NAMES.stream().map((name) -> tally(runs, name)).collect(Collectors.joining(", "));
	}

	/**
	 * A check's title, as both pages head it.
	 * @param name the check's name ({@link MechanismChecks#NAMES})
	 * @return its title
	 */
	static String checkTitle(String name) {
		return Objects.requireNonNull(CHECK_TITLES.get(name), name);
	}

	/**
	 * How many runs pass a check, of those that could make it.
	 * @param runs the runs' checks ({@link MechanismChecks#of})
	 * @param name the check's name
	 * @return {@code 6 of 14}; a dash when no run could make it
	 */
	static String tally(List<JsonNode> runs, String name) {
		List<JsonNode> made = runs.stream().map((run) -> run.path(name)).filter(JsonNode::isObject).toList();
		if (made.isEmpty()) {
			return Figures.NONE;
		}
		return made.stream().filter(MechanismChecks::passes).count() + " of " + made.size();
	}

	private static List<String> titles() {
		List<String> titles = new ArrayList<>(List.of("Experiment", "Sample"));
		MechanismChecks.NAMES.forEach((name) -> titles.add(checkTitle(name) + CELL_DETAILS.getOrDefault(name, "")));
		titles.add("Counted runs passing: " + String.join(", ", MechanismChecks.NAMES));
		return List.copyOf(titles);
	}

	// 0.5, 0.75 and 0.9
	private static String shares() {
		return Figures
			.andList(MechanismChecks.SHARES.stream().map((share) -> PythonFormat.format(share, "g")).toList());
	}

	private static String note() {
		return "Each experiment's latest run, and how many of its counted runs (those not disturbed) pass each check, "
				+ "of the runs that could make it. Busy cores: every modelled container's, at every step at or below "
				+ "both knees, within " + CheckCells.coresTolerance() + " of the measured, whichever is wider. "
				+ "Shape: the p95 at " + shares() + " of each side's own knee, the measured curve at the measured "
				+ "knee's shares and the model's at the predicted knee's (between two steps the logarithm of the p95 "
				+ "is interpolated in the load), within criterion 2's tolerance: the curve's shape apart from where "
				+ "it bends; the share furthest outside it is named. Bottleneck: the container with the largest share "
				+ "of the CPUs its cpuset gives it at each side's own knee (its busy cores interpolated between the "
				+ "steps around the knee, a container behind a queue left out); a knee is CPU-bound from "
				+ Figures.magnitude(PythonValues.number(MechanismChecks.CPU_BOUND_SHARE))
				+ ", the engine's own line for a hot resource, and the check passes when the same container binds "
				+ "both knees or none binds either. It sees only CPU: a knee set by a pool, a lock or the tail reads "
				+ "as not CPU-bound. A dash is a check the run cannot make: a knee beyond the ladder, or no resources "
				+ "or cpusets recorded. The checks are computed from the committed comparisons (ADR-0126); none was "
				+ "sealed before the runs.";
	}

}
