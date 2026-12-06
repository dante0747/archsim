package io.archsim.engine.parity;

import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Where the Java's summary of a group of seeds departs from the frozen engine's
 * (ADR-0138), and how it is compared with it all the same. Where some runs had not
 * finished, the frozen engine gave the finished runs' verdict as the group's when they
 * agreed; the Java gives none until every run has finished, and adds how many have to the
 * summary's text. Read as the frozen engine's, such a summary takes the frozen engine's
 * verdict, {@code holds} or {@code fails}, where the Java gave none, and its text, where
 * the Java's is the same but for that count. A summary that departs otherwise is left as
 * it is, for the comparison to show.
 */
public final class UnfinishedSeedDepartures {

	private static final String VERDICT = "verdict";

	private static final String TEXT = "text";

	/** The verdicts of finished runs that agree, which the Java withholds. */
	private static final List<String> AGREEING = List.of("holds", "fails");

	/** Between the parts of a summary's text. */
	private static final String SEPARATOR = " · ";

	private UnfinishedSeedDepartures() {
	}

	/**
	 * The Java's output, read as Python's where its summary of a group of seeds departs
	 * so.
	 * @param java the Java's output
	 * @param python Python's output of the same call
	 * @return the Java's output where it holds no such summary, or where it departs
	 * otherwise; else a copy, read as Python's
	 */
	public static JsonNode asRecorded(JsonNode java, JsonNode python) {
		if (!unfinished(java, python) || !verdictDepartsAsRuled(java, python) || !textDepartsAsRuled(java, python)) {
			return java;
		}
		ObjectNode read = (ObjectNode) java.deepCopy();
		read.set(VERDICT, python.get(VERDICT).deepCopy());
		read.set(TEXT, python.get(TEXT).deepCopy());
		return read;
	}

	// both summarize the same group of seeds, and some of its runs had not finished
	private static boolean unfinished(JsonNode java, JsonNode python) {
		return isSummary(java) && isSummary(python) && java.path("finished").intValue() < java.path("runs").intValue();
	}

	// the same verdict, or none where the frozen engine found the finished runs agreeing:
	// runs that disagree are borderline whatever the others do
	private static boolean verdictDepartsAsRuled(JsonNode java, JsonNode python) {
		if (java.get(VERDICT).equals(python.get(VERDICT))) {
			return true;
		}
		return java.get(VERDICT).isNull() && AGREEING.contains(python.path(VERDICT).stringValue(""));
	}

	// the same text but for how many runs have finished
	private static boolean textDepartsAsRuled(JsonNode java, JsonNode python) {
		String finishing = java.path("finished").intValue() + " of " + java.path("runs").intValue() + " runs finished";
		String text = java.get(TEXT).stringValue();
		String withoutIt = text.replace(SEPARATOR + finishing, "").replace(finishing + SEPARATOR, "");
		return !withoutIt.equals(text) && withoutIt.equals(python.get(TEXT).stringValue());
	}

	// a summary of seeds gives each finished run's verdict, the group's, and its text
	private static boolean isSummary(JsonNode output) {
		return output.has("perRun") && output.has(VERDICT) && output.path(TEXT).isString();
	}

}
