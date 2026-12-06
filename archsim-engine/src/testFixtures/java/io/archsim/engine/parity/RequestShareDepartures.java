package io.archsim.engine.parity;

import java.util.List;
import java.util.Optional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Where the Java's comparison of two runs departs from the frozen engine's, and how it is
 * compared with it all the same (ADR-0136). The Java judges a share of requests (the
 * success, error and timeout rates) on its side that was the smaller in the first run,
 * and calls it about the same when it moved within the noise of the requests each run
 * counted; the frozen engine judged the share itself within 3% of the first run's. Where
 * a share's verdict departs on the same two figures, and the Java's points the way they
 * moved or calls them about the same, it reads as the frozen engine's; so do the
 * comparison's sentences when they differ by the one on the success rate alone. A
 * comparison that departs otherwise is left as it is, for the comparison to show.
 */
public final class RequestShareDepartures {

	private static final List<String> SHARES = List.of("successRate", "errorRate", "timeoutRate");

	private static final String KPIS = "kpis";

	private static final String VERDICT = "verdict";

	private static final String EXPLANATIONS = "explanations";

	/** How a comparison begins its sentence on a success rate that changed. */
	private static final String SENTENCE = "Success rate changed from ";

	private RequestShareDepartures() {
	}

	/**
	 * The Java's output, read as Python's where its comparison of a share of requests
	 * departs so.
	 * @param java the Java's output
	 * @param python Python's output of the same call
	 * @return the Java's output where it holds no such comparison, or where it departs
	 * otherwise; else a copy, read as Python's
	 */
	public static JsonNode asRecorded(JsonNode java, JsonNode python) {
		if (!isComparison(java) || !isComparison(python) || !departsAsRuled(java, python)
				|| !sentencesDepartAsRuled(java, python)) {
			return java;
		}
		ObjectNode read = (ObjectNode) java.deepCopy();
		for (String share : SHARES) {
			Optional<JsonNode> pythons = kpi(python, share);
			Optional<ObjectNode> reads = kpi(read, share).map(ObjectNode.class::cast);
			if (pythons.isPresent() && reads.isPresent()) {
				reads.get().set(VERDICT, pythons.get().get(VERDICT));
			}
		}
		read.set(EXPLANATIONS, python.get(EXPLANATIONS).deepCopy());
		return read;
	}

	// some share's verdict departs, and every one that does departs as the rule allows
	private static boolean departsAsRuled(JsonNode java, JsonNode python) {
		boolean departs = false;
		for (String share : SHARES) {
			Optional<JsonNode> javas = kpi(java, share);
			Optional<JsonNode> pythons = kpi(python, share);
			if (javas.isEmpty() || pythons.isEmpty() || javas.get().get(VERDICT).equals(pythons.get().get(VERDICT))) {
				continue;
			}
			if (!allowed(javas.get(), pythons.get())) {
				return false;
			}
			departs = true;
		}
		return departs;
	}

	// on the same figures, the Java calls them about the same or points the way they
	// moved
	private static boolean allowed(JsonNode java, JsonNode python) {
		if (!java.get("a").equals(python.get("a")) || !java.get("b").equals(python.get("b"))) {
			return false;
		}
		String verdict = java.get(VERDICT).stringValue();
		if ("same".equals(verdict)) {
			return true;
		}
		double moved = java.get("b").doubleValue() - java.get("a").doubleValue();
		boolean higherIsBetter = "higher".equals(java.path("better").stringValue());
		boolean improved = higherIsBetter ? moved > 0 : moved < 0;
		return verdict.equals(improved ? "better" : "worse");
	}

	// the sentences are the same but for the one on the success rate
	private static boolean sentencesDepartAsRuled(JsonNode java, JsonNode python) {
		return withoutSuccessSentence(java).equals(withoutSuccessSentence(python));
	}

	private static List<String> withoutSuccessSentence(JsonNode output) {
		return output.get(EXPLANATIONS)
			.valueStream()
			.map(JsonNode::stringValue)
			.filter((sentence) -> !sentence.startsWith(SENTENCE))
			.toList();
	}

	private static Optional<JsonNode> kpi(JsonNode output, String key) {
		return output.get(KPIS).valueStream().filter((kpi) -> key.equals(kpi.path("key").stringValue())).findFirst();
	}

	// a comparison lists its figures and explains them
	private static boolean isComparison(JsonNode output) {
		return output.has(KPIS) && output.get(EXPLANATIONS) instanceof ArrayNode;
	}

}
