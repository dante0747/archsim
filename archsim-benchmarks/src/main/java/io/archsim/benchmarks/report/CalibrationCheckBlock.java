package io.archsim.benchmarks.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.consistency.CalibrationCheck;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.model.text.PythonFormat;

/**
 * The validation page's {@code calibration-check} block (ADR-0125): each experiment's
 * latest run's model against its own calibration ({@code calibration-check.json}), the
 * four checks and whether the model is consistent with what it was calibrated on.
 */
final class CalibrationCheckBlock {

	private static final List<String> TITLES = List.of("Experiment", "Sample", "Top pass (req/s)",
			"Median at the top pass, measured / model with no client network", "Room for the client network",
			"Objective met at every rate the stack met it",
			"p95 within " + CheckCells.p95Tolerance() + " at those rates",
			"Busy cores within " + CheckCells.coresTolerance() + " at every rate", "Consistent");

	private static final String CELLS = " | ";

	private CalibrationCheckBlock() {
	}

	/**
	 * The block of the latest runs under a results folder.
	 * @param comparisons the latest runs' comparisons, in the page's order
	 * @param sources the results, where each run's check is, and the engines
	 * @return the block; that there are no results yet when there are none
	 */
	static String of(List<JsonNode> comparisons, ReportSources sources) {
		if (comparisons.isEmpty()) {
			return ValidationPage.NO_RESULTS;
		}
		return of(comparisons, ValidationPage.samples(comparisons, sources),
				LatestRuns.loadEach(sources.results(), comparisons, KeptRun.CALIBRATION_CHECK));
	}

	/**
	 * The block of some runs.
	 * @param comparisons the runs' comparisons, in the page's order
	 * @param samples each experiment's sample label
	 * @param checks each experiment's {@code calibration-check.json}, for those that have
	 * one
	 * @return the table and its note
	 */
	static String of(List<JsonNode> comparisons, Map<String, String> samples, Map<String, JsonNode> checks) {
		List<String> lines = new ArrayList<>();
		lines.add("| " + String.join(CELLS, TITLES) + " |");
		lines.add("|" + " --- |".repeat(TITLES.size()));
		for (JsonNode comparison : comparisons) {
			String experiment = comparison.get("experiment").stringValue();
			lines.add(row(experiment, samples.getOrDefault(experiment, ""), checks.get(experiment)));
		}
		lines.add("");
		lines.add(note(checks.values()));
		return String.join("\n", lines);
	}

	private static String row(String experiment, String sample, @Nullable JsonNode file) {
		String lead = "| [" + experiment + "](#" + experiment + ") | "
				+ SummaryBlocks.SAMPLE_TEXT.getOrDefault(sample, sample) + CELLS;
		if (file == null) {
			return lead + "- | - | - | - | - | - | not checked |";
		}
		JsonNode checks = file.get("checks");
		JsonNode network = checks.path("clientNetwork");
		return lead + topPass(file, network) + CELLS + median(network) + CELLS + CheckCells.verdict(network) + CELLS
				+ objective(checks.path("objective"), file.get("rates").size()) + CELLS + p95(checks.path("p95"))
				+ CELLS + CheckCells.cores(checks.path("cores")) + CELLS + consistent(checks.path("consistent")) + " |";
	}

	// the anchor's pass, or the staircase's top rate without an anchor
	private static String topPass(JsonNode file, JsonNode network) {
		JsonNode rates = file.get("rates");
		return Figures.rate(network.isObject() ? network.get("rateRps") : rates.get(rates.size() - 1).get("rateRps"));
	}

	// 0.48 / 0.53 ms (+10%), or 2.13 / 1,481 ms (695 times) once the model is twice the
	// stack or more
	private static String median(JsonNode network) {
		if (!network.isObject()) {
			return Figures.NONE;
		}
		JsonNode excess = network.get("excess");
		String howMuch = (excess.doubleValue() >= 1.0)
				? PythonFormat.format(1.0 + excess.doubleValue(), ".0f") + " times" : Figures.percent(excess);
		return Figures.milliseconds(network.get("measuredP50")) + " / "
				+ Figures.milliseconds(network.get("modelP50WithoutClientLatency")) + " ms (" + howMuch + ")";
	}

	// judged only at the rates the stack met the objective at: yes (2 of 3 rates)
	private static String objective(JsonNode objective, int calibratedRates) {
		if (!objective.isObject()) {
			return Figures.NONE;
		}
		if (objective.get("pass").booleanValue()) {
			return "yes (" + objective.get("judgedAt").size() + " of " + calibratedRates + " rates)";
		}
		return "no: missed at " + Figures.rates(objective.get("missedAt").valueStream().toList());
	}

	// yes, or the rate furthest outside the tolerance: no: 2,875 req/s, 0.23 of the
	// measured
	private static String p95(JsonNode p95) {
		if (!p95.isObject() || p95.get("pass").booleanValue()) {
			return CheckCells.verdict(p95);
		}
		JsonNode worst = p95.get("worst");
		return "no: " + Figures.rate(worst.get("rateRps")) + " req/s, " + howFar(worst.get("ratio"));
	}

	// 0.23 of the measured, or 4.50 times the measured: two decimals, so that a ratio
	// just outside the factor of 2 never reads as 2.0
	private static String howFar(JsonNode ratio) {
		if (!ratio.isNumber()) {
			return "no p95 in the model";
		}
		return (ratio.doubleValue() > 1.0) ? Figures.format(ratio, ".2f") + " times the measured"
				: Figures.format(ratio, ".2f") + " of the measured";
	}

	// a dash where no check could be made
	private static String consistent(JsonNode consistent) {
		return consistent.isBoolean() ? CheckCells.verdict(consistent.booleanValue()) : Figures.NONE;
	}

	private static String note(Iterable<JsonNode> checks) {
		TreeSet<String> engines = new TreeSet<>();
		checks.forEach((check) -> engines.add(check.get("engineVersion").stringValue()));
		String engine = engines.isEmpty() ? "today's engine" : "engine " + Figures.andList(List.copyOf(engines));
		return "Each experiment's latest run, simulated again by " + engine + " at each rate of its calibration "
				+ "staircase for " + CalibrationCheck.WINDOW.measured() + " s after " + CalibrationCheck.WINDOW.warmup()
				+ " s of warm-up, against the median of the passes at that rate (`calibration-check`; each run's "
				+ "`calibration-check.json` has every rate's p50, p95, success rate and busy cores). The objective "
				+ "and the p95 are judged at the rates where the stack met the objective, the p95 by criterion 2's "
				+ "rule, and the worst rate is named. The median is the model's at the top pass with "
				+ "no client network, as the harness's anchor simulated it while it calibrated: the anchor sets the "
				+ "client's latency so that the two medians agree and floors it at zero, so a model median above "
				+ "the measured one leaves no room for the network the real requests crossed. Busy cores are within "
				+ "the tolerance when the model is within " + CheckCells.coresTolerance() + " of the measured ones, "
				+ "whichever is wider. A dash is a check the calibration cannot make. The checks are computed after "
				+ "the runs and were not sealed before them.";
	}

}
