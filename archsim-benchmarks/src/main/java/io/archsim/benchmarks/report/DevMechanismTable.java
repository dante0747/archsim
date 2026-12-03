package io.archsim.benchmarks.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.mechanism.MechanismChecks;

/**
 * The development page's table of how each engine's counted runs reach their knee
 * (ADR-0126): for each check of {@link MechanismChecks}, how many of the runs that could
 * make it pass. It shows the counts; ADR-0126's rules for a model change pair the runs.
 */
final class DevMechanismTable {

	private static final String LEAD = "How each engine's counted runs reach their knee (ADR-0126; "
			+ "docs/validation.md, How the model reaches its knee): for each check, the runs that pass it of those "
			+ "that could make it.";

	private static final String CELLS = " | ";

	private DevMechanismTable() {
	}

	/**
	 * The table, with its lead line.
	 * @param engines the engines, in the page's order
	 * @param runs each engine's counted runs' checks
	 * @return the lines
	 */
	static List<String> lines(List<String> engines, Map<String, List<JsonNode>> runs) {
		List<String> lines = new ArrayList<>(List.of(LEAD, ""));
		lines.addAll(header());
		engines.forEach((engine) -> lines.add(row(engine, runs.getOrDefault(engine, List.of()))));
		return lines;
	}

	private static List<String> header() {
		return List.of("| Engine | "
				+ MechanismChecks.NAMES.stream().map(MechanismBlock::checkTitle).collect(Collectors.joining(CELLS))
				+ " |", "| --- ".repeat(MechanismChecks.NAMES.size() + 1) + "|");
	}

	// | 1.6.0 | 33 of 56 | 9 of 56 | 31 of 53 |
	private static String row(String engine, List<JsonNode> checks) {
		return "| " + engine + CELLS
				+ MechanismChecks.NAMES.stream()
					.map((name) -> MechanismBlock.tally(checks, name))
					.collect(Collectors.joining(CELLS))
				+ " |";
	}

}
