package io.archsim.mcp;

import java.util.Map;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.text.PythonJson;

/**
 * The runs of the recorded session whose monthly cost departs from the Python server's
 * because a queue carries priced calls (ADR-0118): the Java bills those calls at what a
 * message cost over the whole run, for each message the queue accepts at the base load,
 * Python as measured in the run's buckets at the base load, a burst's backlog included.
 * Each such run's monthly cost must be the Java's listed for its design, and Python's is
 * then read in its place, in the run's summary.
 */
final class QueueCarriedCosts {

	private static final String COST = "monthlyCostUsd";

	/** The Java's monthly cost of each departing design, by its name. */
	private static final Map<String, Double> LISTED = Map.of("Notifications: one campaign, three providers' quotas",
			92903.10455833342);

	private QueueCarriedCosts() {
	}

	/**
	 * An answer of the Java's, with Python's monthly cost where a queue's carried calls
	 * make it depart.
	 * @param request the request both servers answered
	 * @param python Python's answer
	 * @param java the Java's answer, changed in place
	 * @return the Java's answer
	 * @throws AssertionError when a listed design's run costs other than what is listed
	 */
	static JsonNode asPython(JsonNode request, JsonNode python, JsonNode java) {
		Double listed = LISTED.get(request.at("/params/arguments/document/metadata/name").stringValue(""));
		JsonNode summary = java.at("/result/structuredContent");
		if (listed == null || !"simulate".equals(request.at("/params/name").stringValue(""))
				|| !(summary instanceof ObjectNode costed)) {
			return java;
		}
		double cost = costed.path(COST).doubleValue();
		if (cost != listed) {
			throw new AssertionError("the Java's run costs " + cost + " a month, not the " + listed + " listed");
		}
		JsonNode pythons = python.at("/result/structuredContent/" + COST);
		costed.set(COST, pythons);
		for (JsonNode content : java.at("/result/content")) {
			String json = content.path("text").stringValue("");
			if (json.startsWith("{") && content instanceof ObjectNode written) {
				JsonNode value = McpSession.JSON.readTree(json);
				if (value instanceof ObjectNode parsed && parsed.has(COST)) {
					parsed.set(COST, pythons);
					written.put("text", PythonJson.writePydantic(value, 2));
				}
			}
		}
		return java;
	}

}
