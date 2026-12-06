package io.archsim.mcp;

import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.text.PythonJson;
import io.archsim.parity.UpgradeNoteDepartures;

/**
 * The recorded session's answers about a design at an older schema, read as the Python
 * server gave them (ADR-0139): {@code validate_design} and {@code simulate} without their
 * {@code upgrades}, and a run's report without its notes on the upgrade, each exactly
 * what the design's upgrade gives ({@link UpgradeNoteDepartures}), in the structured
 * content and in the JSON text alike. The other tools' answers say nothing of the
 * upgrade.
 */
final class UpgradeAnswers {

	/** The tools whose answers carry what upgrading the design changed. */
	private static final Set<String> SAYING = Set.of("validate_design", "simulate");

	private UpgradeAnswers() {
	}

	/**
	 * An answer of the Java's, without what it says of the design's upgrade.
	 * @param request the request both servers answered
	 * @param java the Java's answer, changed in place
	 * @param design the design the answer is about, as recorded; a missing node for none
	 * @return the Java's answer
	 * @throws AssertionError when an answer that says what the upgrade changed does not
	 * say exactly that
	 */
	static JsonNode asPython(JsonNode request, JsonNode java, JsonNode design) {
		if (!(java.get("result") instanceof ObjectNode result) || result.path("isError").asBoolean()) {
			return java;
		}
		boolean saying = SAYING.contains(request.at("/params/name").stringValue(""));
		if (result.get("structuredContent") instanceof ObjectNode structured) {
			result.set("structuredContent", asRecorded(structured, design, saying));
		}
		for (JsonNode content : result.path("content")) {
			String json = content.path("text").stringValue("");
			if (json.startsWith("{") && content instanceof ObjectNode written) {
				JsonNode value = McpSession.JSON.readTree(json);
				JsonNode recorded = asRecorded(value, design, saying);
				if (!recorded.equals(value)) {
					written.put("text", PythonJson.writePydantic(recorded, 2));
				}
			}
		}
		return java;
	}

	// a report without its notes on the upgrade, an answer that says what it changed
	// without its upgrades, anything else as it is
	private static JsonNode asRecorded(JsonNode value, JsonNode design, boolean saying) {
		if (value.has("reportVersion")) {
			return UpgradeNoteDepartures.reportAsRecorded(value, design);
		}
		return saying ? UpgradeNoteDepartures.answerAsRecorded(value, design) : value;
	}

}
