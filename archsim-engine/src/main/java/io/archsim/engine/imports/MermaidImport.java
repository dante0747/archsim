package io.archsim.engine.imports;

import java.util.Set;

import org.jspecify.annotations.Nullable;

import io.archsim.model.component.ComponentRegistry;

/**
 * A design from a Mermaid flowchart (ADR-0140), alone or in a markdown file such as an
 * RFC: a part per box on the request path, a link per arrow, and the report of what was
 * guessed and what was left out. ArchSim's own Mermaid export reads back as it was
 * written.
 */
public final class MermaidImport {

	/** What the import reads, in the words of a refusal. */
	static final String WHAT = "a Mermaid flowchart";

	private static final String SOURCE = "Mermaid";

	/** The kinds of Mermaid diagram the import reads. */
	private static final Set<String> FLOWCHARTS = Set.of("flowchart", "graph", "flowchart-elk");

	/** Mermaid's other kinds of diagram, which a refusal names. */
	private static final Set<String> OTHER_DIAGRAMS = Set.of("sequenceDiagram", "classDiagram", "stateDiagram",
			"stateDiagram-v2", "erDiagram", "journey", "gantt", "pie", "quadrantChart", "requirementDiagram",
			"gitGraph", "C4Context", "C4Container", "C4Component", "C4Dynamic", "C4Deployment", "mindmap", "timeline",
			"sankey-beta", "xychart-beta", "block-beta", "packet-beta", "kanban", "architecture-beta");

	private final ComponentRegistry registry;

	/**
	 * Imports designs made of a registry's types.
	 * @param registry the component types
	 */
	public MermaidImport(ComponentRegistry registry) {
		this.registry = registry;
	}

	/**
	 * A design from a Mermaid flowchart, before validation, with the import report.
	 * @param text the flowchart, or markdown holding it in a {@code mermaid} block
	 * @param name the design's name; {@code null} or empty for the diagram's title
	 * @return the design and the report
	 * @throws ImportRefusedException when the text is not a flowchart, draws no box, or
	 * draws more boxes or arrows than a design holds parts or links
	 */
	public ImportedDesign read(String text, @Nullable String name) {
		MermaidText mermaid = MermaidText.of(text, FLOWCHARTS::contains);
		if (!FLOWCHARTS.contains(mermaid.kind())) {
			throw new ImportRefusedException(OTHER_DIAGRAMS.contains(mermaid.kind())
					? "not a Mermaid flowchart: a " + mermaid.kind() + " (ArchSim reads flowchart and graph diagrams)"
					: "not a Mermaid diagram: it does not start with flowchart or graph");
		}
		MermaidFlowchart chart = MermaidFlowchart.read(mermaid);
		if (chart.isEmpty()) {
			throw new ImportRefusedException(WHAT + " with no boxes");
		}
		DiagramDesign design = new DiagramDesign(this.registry, SOURCE,
				DiagramDesign.name(name, mermaid.title(), SOURCE), mermaid.exported());
		chart.into(design);
		return design.build();
	}

}
