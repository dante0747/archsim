package io.archsim.mcp;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import io.modelcontextprotocol.server.McpServerFeatures.SyncPromptSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.PromptMessage;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;

/**
 * Building a design from an architecture diagram (ADR-0140): a guide an agent follows,
 * served as a resource the server's instructions name, and a prompt a user picks, which
 * asks for a design from their diagram by the guide.
 */
final class DesignFromDiagram {

	/** The guide's resource. */
	static final String GUIDE_URI = "archsim://guides/design-from-diagram";

	private static final String PROMPT = "design_from_diagram";

	private static final String DIAGRAM = "diagram";

	/** The guide, read once. */
	private static final String GUIDE_TEXT = read();

	/** What the prompt asks when the user gives the diagram after it. */
	private static final String ASK_FOR_THE_DIAGRAM_NEXT = "Build an ArchSim design from the architecture "
			+ "diagram I give you next, by this guide.\n\n";

	/** What the prompt asks when the diagram is its argument. */
	private static final String ASK_FROM_THE_DIAGRAM_BELOW = "Build an ArchSim design from the architecture "
			+ "diagram at the end, by this guide.\n\n";

	private static final String DIAGRAM_HEADING = "\n## The diagram\n\n";

	/**
	 * The fence of a markdown code block, when the text holds no longer run of backticks.
	 */
	private static final int SHORTEST_FENCE = 3;

	private static final Pattern BACKTICKS = Pattern.compile("`+");

	private DesignFromDiagram() {
	}

	/**
	 * The guide.
	 * @return its markdown
	 */
	static String guide() {
		return GUIDE_TEXT;
	}

	/**
	 * The prompt, as the definitions describe it.
	 * @param definitions what the server says it offers
	 * @return its specification
	 */
	static SyncPromptSpecification prompt(ServerDefinitions definitions) {
		McpSchema.Prompt prompt = Objects.requireNonNull(definitions.prompts().get(PROMPT), PROMPT);
		return new SyncPromptSpecification(prompt, (exchange, request) -> answer(prompt.description(),
				Objects.requireNonNullElse(request.arguments(), Map.of())));
	}

	/**
	 * The prompt's message: the guide, and the diagram when one is given.
	 * @param description the prompt's description
	 * @param arguments its arguments
	 * @return one message from the user
	 */
	static GetPromptResult answer(String description, Map<String, Object> arguments) {
		if (!(arguments.get(DIAGRAM) instanceof String diagram) || diagram.isBlank()) {
			return message(description, ASK_FOR_THE_DIAGRAM_NEXT + GUIDE_TEXT);
		}
		return message(description, ASK_FROM_THE_DIAGRAM_BELOW + GUIDE_TEXT + DIAGRAM_HEADING + fenced(diagram));
	}

	private static GetPromptResult message(String description, String text) {
		return GetPromptResult.builder(List.of(new PromptMessage(Role.USER, TextContent.builder(text).build())))
			.description(description)
			.build();
	}

	/**
	 * Text as a markdown code block whose fence no run of backticks in it closes, as a
	 * diagram copied from a markdown file may hold.
	 * @param text the text
	 * @return the block, ending in a line feed
	 */
	private static String fenced(String text) {
		int longest = BACKTICKS.matcher(text).results().mapToInt((run) -> run.end() - run.start()).max().orElse(0);
		String fence = "`".repeat(Math.max(SHORTEST_FENCE, longest + 1));
		return fence + "\n" + text.stripTrailing() + "\n" + fence + "\n";
	}

	private static String read() {
		try (InputStream guide = Objects.requireNonNull(
				DesignFromDiagram.class.getResourceAsStream("design-from-diagram.md"), "design-from-diagram.md")) {
			return new String(guide.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
