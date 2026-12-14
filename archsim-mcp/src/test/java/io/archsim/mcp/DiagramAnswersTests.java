package io.archsim.mcp;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * The recorded session's listings read as the Python server's where the Java has added
 * what builds a design from a diagram (ADR-0140), and only there.
 */
class DiagramAnswersTests {

	private static final JsonNode PYTHON_RESOURCES = McpSession.JSON.readTree("""
			{"result": {"resources": [{"uri": "archsim://schema/architecture"}]}}""");

	@Test
	void asPython_instructionsNamingTheGuide_areThePythonServers() {
		JsonNode python = McpSession.JSON.readTree("{\"result\": {\"instructions\": \"Simulates.\"}}");
		JsonNode java = McpSession.JSON.readTree("""
				{"result": {"instructions": "Simulates. To build a design from an architecture diagram, \
				follow archsim://guides/design-from-diagram."}}""");

		JsonNode read = DiagramAnswers.asPython(request("initialize"), python, java);

		assertThat(read).isEqualTo(python);
	}

	@Test
	void asPython_instructionsSayingMore_failsTheComparison() {
		JsonNode python = McpSession.JSON.readTree("{\"result\": {\"instructions\": \"Simulates.\"}}");
		JsonNode java = McpSession.JSON.readTree("{\"result\": {\"instructions\": \"Simulates. And more.\"}}");

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> DiagramAnswers.asPython(request("initialize"), python, java));
	}

	@Test
	void asPython_resourcesEndingWithTheGuide_areThePythonServers() {
		JsonNode java = PYTHON_RESOURCES.deepCopy();
		((ArrayNode) java.at("/result/resources")).add(DiagramAnswers.GUIDE.deepCopy());

		JsonNode read = DiagramAnswers.asPython(request("resources/list"), PYTHON_RESOURCES, java);

		assertThat(read).isEqualTo(PYTHON_RESOURCES);
	}

	@Test
	void asPython_resourcesWithTheGuideWordedOtherwise_failsTheComparison() {
		JsonNode java = PYTHON_RESOURCES.deepCopy();
		((ArrayNode) java.at("/result/resources"))
			.add(((ObjectNode) DiagramAnswers.GUIDE.deepCopy()).put("description", "Another description."));

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> DiagramAnswers.asPython(request("resources/list"), PYTHON_RESOURCES, java));
	}

	@Test
	void asPython_resourcesWithoutTheGuide_failsTheComparison() {
		JsonNode java = PYTHON_RESOURCES.deepCopy();

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> DiagramAnswers.asPython(request("resources/list"), PYTHON_RESOURCES, java));
	}

	@Test
	void asPython_promptsListingThePrompt_areThePythonServers() {
		JsonNode python = McpSession.JSON.readTree("{\"result\": {\"prompts\": []}}");
		JsonNode java = McpSession.JSON.createObjectNode();
		((ObjectNode) java).putObject("result").putArray("prompts").add(DiagramAnswers.PROMPT.deepCopy());

		JsonNode read = DiagramAnswers.asPython(request("prompts/list"), python, java);

		assertThat(read).isEqualTo(python);
	}

	@Test
	void asPython_promptsListingAnother_failsTheComparison() {
		JsonNode python = McpSession.JSON.readTree("{\"result\": {\"prompts\": []}}");
		JsonNode java = McpSession.JSON.readTree("{\"result\": {\"prompts\": [{\"name\": \"review\"}]}}");

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> DiagramAnswers.asPython(request("prompts/list"), python, java));
	}

	@Test
	void asPython_importDesignTakingMermaidAndC4_isThePythonServers() {
		JsonNode python = tools("A design from a file.", "compose", "terraform");
		JsonNode java = tools(DiagramAnswers.IMPORT_DESIGN, "compose", "terraform", "mermaid", "c4");

		JsonNode read = DiagramAnswers.asPython(request("tools/list"), python, java);

		assertThat(read).isEqualTo(python);
	}

	@Test
	void asPython_importDesignTakingAnotherFormat_failsTheComparison() {
		JsonNode python = tools("A design from a file.", "compose", "terraform");
		JsonNode java = tools(DiagramAnswers.IMPORT_DESIGN, "compose", "terraform", "mermaid", "plantuml");

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> DiagramAnswers.asPython(request("tools/list"), python, java));
	}

	// a list of tools holding import_design, described so and taking those formats
	private static JsonNode tools(String description, String... formats) {
		ObjectNode tool = McpSession.JSON.createObjectNode()
			.put("name", "import_design")
			.put("description", description);
		ArrayNode taken = tool.putObject("inputSchema").putObject("properties").putObject("format").putArray("enum");
		for (String format : formats) {
			taken.add(format);
		}
		ObjectNode answer = McpSession.JSON.createObjectNode();
		answer.putObject("result")
			.putArray("tools")
			.add(McpSession.JSON.createObjectNode().put("name", "simulate"))
			.add(tool);
		return answer;
	}

	private static JsonNode request(String method) {
		return McpSession.JSON.createObjectNode().put("method", method);
	}

}
