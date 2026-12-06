package io.archsim.parity;

import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.upgrade.UpgradeChange;
import io.archsim.model.upgrade.Upgrades;

/**
 * Where the Java says what upgrading a recorded design changed (ADR-0139), which the
 * frozen engine never said, and how it is compared all the same. The frozen engine's
 * designs are at schemas 1.3 to 1.7: the Java upgrades each as it reads it, pinning its
 * vCPUs to whole cores and leaving a third-party API's price of 0 unset, and notes each
 * change. The notes end a run's model notes, are an MCP answer's {@code upgrades}, and
 * start what a CLI command prints on standard error. Before comparing, exactly the notes
 * the design's upgrade gives are taken out, where the Java puts them. A report or an
 * answer without all of them, in order, fails at once. A command's standard error may
 * lack them, for a command can refuse before it reads the design (a calibration's mapping
 * is read first); the CLI's tests hold each command that reads one to printing them.
 */
public final class UpgradeNoteDepartures {

	/** What a CLI command prints before each note. */
	private static final String CLI_PREFIX = "note: ";

	/** The key of the notes in an answer. */
	private static final String UPGRADES = "upgrades";

	private UpgradeNoteDepartures() {
	}

	/**
	 * The notes the Java's upgrade of a recorded design gives.
	 * @param design the design as recorded
	 * @return each note, in order; none for a design that cannot be upgraded, which the
	 * Java refuses in its own words
	 */
	public static List<UpgradeChange> of(JsonNode design) {
		return Upgrades.changesOf(design);
	}

	/**
	 * A report of the Java's as the frozen engine wrote it: its model notes without those
	 * its design's upgrade gives, which end them.
	 * @param report the Java's report, which is not changed
	 * @param design the design the run was given, as recorded
	 * @return a copy of the report without those notes; the report itself for a design
	 * whose upgrade gives none
	 * @throws AssertionError when the report's model notes do not end with them
	 */
	public static JsonNode reportAsRecorded(JsonNode report, JsonNode design) {
		List<String> upgrades = of(design).stream().map(UpgradeChange::message).toList();
		if (upgrades.isEmpty()) {
			return report;
		}
		List<String> written = report.at("/assumptions/modelNotes")
			.valueStream()
			.map((note) -> note.stringValue(""))
			.toList();
		if (!endsWith(written, upgrades)) {
			throw new AssertionError("the report's model notes " + written + " do not end with " + upgrades);
		}
		ObjectNode recorded = (ObjectNode) report.deepCopy();
		ArrayNode kept = ((ObjectNode) recorded.get("assumptions")).putArray("modelNotes");
		written.subList(0, written.size() - upgrades.size()).forEach(kept::add);
		return recorded;
	}

	/**
	 * An answer of the Java's as the frozen engine gave it: without the {@code upgrades}
	 * its design's upgrade gives.
	 * @param answer the Java's answer, which is not changed
	 * @param design the design it answers for, as recorded
	 * @return a copy of the answer without them; the answer itself for a design whose
	 * upgrade gives none
	 * @throws AssertionError when the answer's {@code upgrades} are not those
	 */
	public static JsonNode answerAsRecorded(JsonNode answer, JsonNode design) {
		List<UpgradeChange> upgrades = of(design);
		if (upgrades.isEmpty()) {
			return answer;
		}
		if (!UpgradeChange.toJson(upgrades).equals(answer.get(UPGRADES))) {
			throw new AssertionError("the answer's upgrades " + answer.get(UPGRADES) + " are not " + upgrades);
		}
		ObjectNode recorded = (ObjectNode) answer.deepCopy();
		recorded.remove(UPGRADES);
		return recorded;
	}

	/**
	 * What a CLI command printed on standard error as the frozen engine's CLI printed it:
	 * without the line each note of its design's upgrade starts it with.
	 * @param printed what the Java printed
	 * @param design the design the command was given, as recorded
	 * @return the text after those lines; the text itself when it does not start with
	 * them, as when the command refused before it read the design
	 */
	public static String errorAsRecorded(String printed, JsonNode design) {
		StringBuilder lines = new StringBuilder();
		of(design).forEach((note) -> lines.append(CLI_PREFIX).append(note.message()).append('\n'));
		String notes = lines.toString();
		return printed.startsWith(notes) ? printed.substring(notes.length()) : printed;
	}

	private static boolean endsWith(List<String> written, List<String> upgrades) {
		return written.size() >= upgrades.size()
				&& written.subList(written.size() - upgrades.size(), written.size()).equals(upgrades);
	}

}
