package io.archsim.engine.parity;

import java.util.List;
import java.util.stream.Stream;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.simulation.SteadyState;

/**
 * Where the Java's judgement of a quick check's sample departs from the frozen engine's
 * (ADR-0134), and how it is compared with it all the same. The frozen engine read a
 * part's queue from a series named {@code queueLength}, and a backlog from one named
 * {@code backlog}, which no part of either engine writes, so it never found a part's
 * queue growing; the Java reads a part's queue from its {@code queueMean}, which every
 * part writes, and a message queue's backlog from its {@code lag} alone, as the frozen
 * engine did. Read as the frozen engine's, the Java's growing {@code queueMean} series
 * are left out, and the {@code queueLength} and {@code backlog} series the frozen engine
 * found growing, which the Java does not read, are taken from its output (ADR-0040);
 * whether the sample was steady then follows from the other checks, which stay the
 * Java's. A judgement that departs otherwise is left as it is, for the comparison to
 * show.
 */
public final class StationarityDepartures {

	private static final String GROWING = "growing";

	/** The series of a part's queue that only the Java reads. */
	private static final String READ_BY_THE_JAVA = ".queueMean";

	/** The series that only the frozen engine read, which no part writes. */
	private static final List<String> READ_BY_PYTHON = List.of(".queueLength", ".backlog");

	private StationarityDepartures() {
	}

	/**
	 * The Java's output, read as Python's where its judgement of a sample departs so.
	 * @param java the Java's output
	 * @param python Python's output of the same call
	 * @return the Java's output where it holds no such judgement, or where it departs
	 * otherwise; else a copy, read as Python's
	 */
	public static JsonNode asRecorded(JsonNode java, JsonNode python) {
		if (!isJudgement(java) || !isJudgement(python)) {
			return java.deepCopy();
		}
		List<String> recorded = series(python.get(1).get(GROWING));
		List<String> read = Stream
			.concat(series(java.get(1).get(GROWING)).stream().filter((name) -> !name.endsWith(READ_BY_THE_JAVA)),
					recorded.stream().filter(StationarityDepartures::readByPython))
			.sorted()
			.toList();
		if (!read.equals(recorded.stream().sorted().toList())) {
			return java.deepCopy();
		}
		return judgement(java.get(1), recorded);
	}

	// Python's growing series, in its order, and whether that left the sample steady
	private static JsonNode judgement(JsonNode javaChecks, List<String> growing) {
		ObjectNode checks = (ObjectNode) javaChecks.deepCopy();
		ArrayNode series = checks.putArray(GROWING);
		growing.forEach(series::add);
		boolean steady = new SteadyState.Judged(checks.get("throughputDrift").doubleValue(),
				checks.get("keepsUp").doubleValue(), checks.get("p95Drift").doubleValue(), growing)
			.reached();
		return JsonNodeFactory.instance.arrayNode().add(steady).add(checks);
	}

	// a judgement is (steady, checks), its checks naming the series still growing
	private static boolean isJudgement(JsonNode output) {
		return output instanceof ArrayNode array && array.size() == 2 && array.get(0).isBoolean()
				&& array.get(1).has(GROWING);
	}

	private static boolean readByPython(String name) {
		return READ_BY_PYTHON.stream().anyMatch(name::endsWith);
	}

	private static List<String> series(JsonNode names) {
		return names.valueStream().map(JsonNode::stringValue).toList();
	}

}
