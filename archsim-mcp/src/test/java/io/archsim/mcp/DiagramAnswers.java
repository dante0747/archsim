package io.archsim.mcp;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The recorded session's listings, read as the Python server's where the Java has added
 * what builds a design from a diagram (ADR-0140): the sentence of its instructions that
 * names the guide, the guide among its resources, the prompt among its prompts, and the
 * Mermaid and C4 formats among those {@code import_design} takes, with its description
 * saying so. Each must be exactly the one listed here, word for word, else the comparison
 * fails.
 */
final class DiagramAnswers {

	/** The {@code import_design} tool's description, as the Java's server gives it. */
	static final String IMPORT_DESIGN = "A design from a docker-compose file, Kubernetes manifests, a Terraform plan "
			+ "(the JSON of\n    `terraform show -json`), a Mermaid flowchart or a C4 diagram (C4-PlantUML or Mermaid "
			+ "C4; either\n    alone or in markdown such as an RFC), with the import report: what was mapped, what "
			+ "was guessed\n    (marked assumed), what was ignored, links to confirm, and validation issues to fix "
			+ "before a run.";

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

	private static final String MERMAID = "mermaid";

	private static final String C4 = "c4";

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
			case "tools/list" -> withPythonsImportDesign(python, java);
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

	// the import_design tool as Python's, once the Java's takes Mermaid too and says so
	private static void withPythonsImportDesign(JsonNode python, JsonNode java) {
		JsonNode pythons = importDesign(python);
		JsonNode expected = pythons.deepCopy();
		if (expected instanceof ObjectNode tool
				&& tool.at("/inputSchema/properties/format/enum") instanceof ArrayNode formats) {
			tool.put("description", IMPORT_DESIGN);
			formats.add(MERMAID).add(C4);
		}
		JsonNode javas = importDesign(java);
		if (!expected.equals(javas) || !(javas instanceof ObjectNode tool)) {
			throw new AssertionError("the Java's import_design is not Python's taking Mermaid and C4 too: " + javas);
		}
		tool.removeAll();
		tool.setAll((ObjectNode) pythons.deepCopy());
	}

	private static JsonNode importDesign(JsonNode answer) {
		return answer.at("/result/tools")
			.valueStream()
			.filter((tool) -> "import_design".equals(tool.path("name").stringValue("")))
			.findFirst()
			.orElseThrow(() -> new AssertionError("no import_design in " + answer));
	}

	// a listing without the item the Java adds, which it must list once
	private static void without(JsonNode listed, JsonNode added) {
		if (!(listed instanceof ArrayNode items) || items.valueStream().filter(added::equals).count() != 1) {
			throw new AssertionError("the Java's listing does not hold " + added + " once: " + listed);
		}
		items.removeIf(added::equals);
	}

}
