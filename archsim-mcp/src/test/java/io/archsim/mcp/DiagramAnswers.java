package io.archsim.mcp;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The recorded session's listings, read as the Python server's where the Java has added
 * what builds a design from a diagram (ADR-0140): the sentence of its instructions that
 * names the guide, the guide among its resources, and the prompt among its prompts. Each
 * must be exactly the one listed here, word for word, else the comparison fails.
 */
final class DiagramAnswers {

	/** The guide, as the Java lists it among its resources. */
	static final JsonNode GUIDE = McpSession.JSON.readTree("""
			{"uri": "archsim://guides/design-from-diagram", "name": "design_from_diagram",
			 "description": "How to build a design from an architecture diagram, and report what was guessed.",
			 "mimeType": "text/markdown"}""");

	/** The prompt, as the Java lists it, alone. */
	static final JsonNode PROMPT = McpSession.JSON.readTree("""
			{"name": "design_from_diagram", "title": "Design from a diagram",
			 "description": "Build an ArchSim design from an architecture diagram (Mermaid, C4, Excalidraw or \
			Miro JSON, draw.io, a picture of a whiteboard, prose), with a report of what was mapped, guessed and \
			ignored.",
			 "arguments": [{"name": "diagram",
			  "description": "The diagram's text. Leave it empty to attach or paste the diagram instead.",
			  "required": false}]}""");

	/** What the Java's instructions add to Python's. */
	private static final String INSTRUCTION = " To build a design from an architecture diagram, follow "
			+ DesignFromDiagram.GUIDE_URI + ".";

	private DiagramAnswers() {
	}

	/**
	 * An answer of the Java's, with what it adds taken out.
	 * @param request the request both servers answered
	 * @param python Python's answer
	 * @param java the Java's answer, changed in place
	 * @return the Java's answer
	 * @throws AssertionError when an addition is not the one listed
	 */
	static JsonNode asPython(JsonNode request, JsonNode python, JsonNode java) {
		switch (request.path("method").stringValue("")) {
			case "initialize" -> withPythonsInstructions(python, java);
			case "resources/list" -> without(java.at("/result/resources"), GUIDE);
			case "prompts/list" -> without(java.at("/result/prompts"), PROMPT);
			default -> {
				// the other answers add nothing
			}
		}
		return java;
	}

	private static void withPythonsInstructions(JsonNode python, JsonNode java) {
		String pythons = python.at("/result/instructions").stringValue("");
		String expected = pythons + INSTRUCTION;
		if (!(java.get("result") instanceof ObjectNode result)
				|| !expected.equals(result.path("instructions").stringValue(""))) {
			throw new AssertionError("the Java's instructions are not Python's and the guide's sentence: " + java);
		}
		result.put("instructions", pythons);
	}

	// a listing without the item the Java adds, which it must list once
	private static void without(JsonNode listed, JsonNode added) {
		if (!(listed instanceof ArrayNode items) || items.valueStream().filter(added::equals).count() != 1) {
			throw new AssertionError("the Java's listing does not hold " + added + " once: " + listed);
		}
		items.removeIf(added::equals);
	}

}
