package io.archsim.engine.imports;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import io.archsim.model.component.ComponentRegistry;

/**
 * A design from a C4 model diagram (ADR-0140) in C4-PlantUML's macros or a Mermaid C4
 * diagram, alone or in a markdown file such as an RFC: a part per person, system,
 * container or component on the request path, a link per relation, and the report of what
 * was guessed and what was left out.
 */
public final class C4Import {

	/** What the report and the design's provenance call the diagram. */
	static final String SOURCE = "C4";

	private static final String BLOCK_COMMENT_START = "/'";

	private static final String BLOCK_COMMENT_END = "'/";

	private final ComponentRegistry registry;

	/**
	 * Imports designs made of a registry's types.
	 * @param registry the component types
	 */
	public C4Import(ComponentRegistry registry) {
		this.registry = registry;
	}

	/**
	 * A design from a C4 diagram, before validation, with the import report.
	 * @param text the diagram, or markdown holding it in a code block
	 * @param name the design's name; {@code null} or empty for the diagram's title
	 * @return the design and the report
	 * @throws ImportRefusedException when the text draws no C4 element, or more elements
	 * or relations than a design holds parts or links
	 */
	public ImportedDesign read(String text, @Nullable String name) {
		String diagram = MarkdownBlock.of(text)
			.stream()
			.map(MarkdownBlock::text)
			.filter(C4Diagram::drawsElements)
			.findFirst()
			.orElse(text);
		return read(statements(diagram), "", name);
	}

	/**
	 * A design from a C4 diagram's statements, as C4-PlantUML or a Mermaid C4 diagram
	 * gives them.
	 * @param statements the diagram's statements, comments left out
	 * @param title the title around the diagram (a Mermaid front matter's), which its own
	 * {@code title} overrules; empty for none
	 * @param name the design's name; {@code null} or empty for the diagram's title
	 * @return the design and the report
	 * @throws ImportRefusedException when the diagram draws no element, or more elements
	 * or relations than a design holds parts or links
	 */
	ImportedDesign read(List<String> statements, String title, @Nullable String name) {
		C4Diagram diagram = C4Diagram.read(statements);
		if (diagram.isEmpty()) {
			throw new ImportRefusedException("not a C4 diagram: it has no Person, System, Container or Component");
		}
		String titled = diagram.title().isEmpty() ? title : diagram.title();
		DiagramDesign design = new DiagramDesign(this.registry, SOURCE, DiagramDesign.name(name, titled, SOURCE),
				false);
		diagram.into(design);
		return design.build();
	}

	/**
	 * A diagram's lines, PlantUML's comments ({@code '} and {@code /' '/}) and Mermaid's
	 * ({@code %%}) left out.
	 * @param diagram the diagram
	 * @return its lines that may draw something
	 */
	private static List<String> statements(String diagram) {
		List<String> statements = new ArrayList<>();
		boolean inComment = false;
		for (String line : diagram.split("\\R", -1)) {
			String stripped = line.strip();
			if (inComment || stripped.startsWith(BLOCK_COMMENT_START)) {
				inComment = !stripped.endsWith(BLOCK_COMMENT_END);
			}
			else if (!stripped.startsWith("'") && !stripped.startsWith("%%")) {
				statements.add(stripped);
			}
		}
		return statements;
	}

}
