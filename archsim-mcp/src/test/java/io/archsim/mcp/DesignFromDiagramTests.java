package io.archsim.mcp;

import java.io.IOException;
import java.util.Map;

import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Building a design from an architecture diagram (ADR-0140): the prompt a user picks, and
 * the same guide as a resource for an agent to find. The recorded session holds the
 * listings and the instructions that name the guide, through {@link DiagramAnswers}.
 */
@Timeout(60)
class DesignFromDiagramTests {

	private static final String TITLE = "# Build an ArchSim design from an architecture diagram";

	@Test
	void promptsList_designFromDiagram_takesTheDiagramOptionally() throws IOException {
		try (McpSession session = McpSession.initialized(null)) {
			JsonNode prompts = session.request("prompts/list", null);

			assertThat(prompts.at("/result/prompts/0/name").stringValue()).isEqualTo("design_from_diagram");
			assertThat(prompts.at("/result/prompts/0/arguments/0/name").stringValue()).isEqualTo("diagram");
			assertThat(prompts.at("/result/prompts/0/arguments/0/required").asBoolean()).isFalse();
		}
	}

	@Test
	void promptsGet_aDiagram_asksForADesignFromItByTheGuide() throws IOException {
		try (McpSession session = McpSession.initialized(null)) {
			JsonNode prompt = session.request("prompts/get", McpSession.JSON.readTree("""
					{"name": "design_from_diagram", "arguments": {"diagram": "web -> api -> orders db"}}"""));

			assertThat(prompt.at("/result/messages/0/role").stringValue()).isEqualTo("user");
			assertThat(prompt.at("/result/messages/0/content/text").stringValue()).contains(TITLE)
				.endsWith("web -> api -> orders db\n```\n");
		}
	}

	@Test
	void promptsGet_noDiagram_asksForTheOneTheUserGivesNext() throws IOException {
		try (McpSession session = McpSession.initialized(null)) {
			JsonNode prompt = session.request("prompts/get",
					McpSession.JSON.readTree("{\"name\": \"design_from_diagram\"}"));

			assertThat(prompt.at("/result/messages/0/content/text").stringValue())
				.startsWith("Build an ArchSim design from the architecture diagram I give you next")
				.contains(TITLE);
		}
	}

	@Test
	void resourcesRead_theGuide_isTheTextThePromptFollows() throws IOException {
		try (McpSession session = McpSession.initialized(null)) {
			JsonNode guide = session.request("resources/read",
					McpSession.JSON.createObjectNode().put("uri", DesignFromDiagram.GUIDE_URI));
			JsonNode prompt = session.request("prompts/get",
					McpSession.JSON.readTree("{\"name\": \"design_from_diagram\"}"));

			assertThat(guide.at("/result/contents/0/mimeType").stringValue()).isEqualTo("text/markdown");
			assertThat(prompt.at("/result/messages/0/content/text").stringValue())
				.endsWith(guide.at("/result/contents/0/text").stringValue());
		}
	}

	@Test
	void answer_aDiagramWithACodeFence_fencesItWithMoreBackticks() {
		GetPromptResult answer = DesignFromDiagram.answer("",
				Map.of("diagram", "```mermaid\nflowchart LR\n  a --> b\n```"));

		assertThat(text(answer)).endsWith("\n````\n```mermaid\nflowchart LR\n  a --> b\n```\n````\n");
	}

	@Test
	void answer_aBlankDiagram_asksForTheOneTheUserGivesNext() {
		GetPromptResult answer = DesignFromDiagram.answer("", Map.of("diagram", "  \n"));

		assertThat(text(answer)).startsWith("Build an ArchSim design from the architecture diagram I give you next");
	}

	private static String text(GetPromptResult answer) {
		return ((TextContent) answer.messages().getFirst().content()).text();
	}

}
