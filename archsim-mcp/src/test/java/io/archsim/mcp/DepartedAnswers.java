package io.archsim.mcp;

import java.util.function.BinaryOperator;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.text.PythonJson;

/**
 * A tool's answers of the Java's server read as the Python server's through a departure:
 * the answer's structured content, and each JSON text it carries, read against Python's.
 */
final class DepartedAnswers {

	private final String tool;

	private final BinaryOperator<JsonNode> departure;

	/**
	 * Reads a tool's answers so.
	 * @param tool the tool, such as {@code compare}
	 * @param departure reads the Java's output against Python's, as a parity departure's
	 * {@code asRecorded} does
	 */
	DepartedAnswers(String tool, BinaryOperator<JsonNode> departure) {
		this.tool = tool;
		this.departure = departure;
	}

	/**
	 * An answer of the Java's, read as Python's where the tool's output departs so.
	 * @param request the request both servers answered
	 * @param python Python's answer
	 * @param java the Java's answer, changed in place
	 * @return the Java's answer
	 */
	JsonNode read(JsonNode request, JsonNode python, JsonNode java) {
		if (!this.tool.equals(request.at("/params/name").stringValue(""))
				|| !(java.at("/result") instanceof ObjectNode result)) {
			return java;
		}
		JsonNode structured = result.path("structuredContent");
		if (structured.isObject()) {
			result.set("structuredContent", this.departure.apply(structured, python.at("/result/structuredContent")));
		}
		JsonNode pythonContent = python.at("/result/content");
		JsonNode content = result.path("content");
		for (int i = 0; i < content.size() && i < pythonContent.size(); i++) {
			readText(content.get(i), pythonContent.get(i).path("text").stringValue(""));
		}
		return java;
	}

	// a JSON text the answer carries, read as Python's where it departs so
	private void readText(JsonNode content, String pythons) {
		String text = content.path("text").stringValue("");
		if (!text.startsWith("{") || !pythons.startsWith("{") || !(content instanceof ObjectNode written)) {
			return;
		}
		JsonNode java = McpSession.JSON.readTree(text);
		JsonNode read = this.departure.apply(java, McpSession.JSON.readTree(pythons));
		if (!read.equals(java)) {
			written.put("text", PythonJson.writePydantic(read, 2));
		}
	}

}
