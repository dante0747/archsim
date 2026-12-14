package io.archsim.engine.imports;

import java.util.Set;

import org.jspecify.annotations.Nullable;

import io.archsim.model.component.ComponentRegistry;

/**
 * A design from a Mermaid flowchart (ADR-0140), alone or in a markdown file such as an
 * RFC: a part per box on the request path, a link per arrow, and the report of what was
 * guessed and what was left out. ArchSim's own Mermaid export reads back as it was
 * written. Mermaid's C4 diagrams are read as C4 ({@link C4Import}).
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
			"gitGraph", "mindmap", "timeline", "sankey-beta", "xychart-beta", "block-beta", "packet-beta", "kanban",
			"architecture-beta");

	/** Mermaid's C4 diagrams, which the C4 import reads. */
	private static final Set<String> C4_DIAGRAMS = Set.of("C4Context", "C4Container", "C4Component", "C4Dynamic",
			"C4Deployment");

	private final ComponentRegistry registry;

	private final C4Import c4;

	/**
	 * Imports designs made of a registry's types.
	 * @param registry the component types
	 * @param c4 the import that reads Mermaid's C4 diagrams
	 */
	public MermaidImport(ComponentRegistry registry, C4Import c4) {
		this.registry = registry;
		this.c4 = c4;
	}

	/**
	 * A design from a Mermaid flowchart, before validation, with the import report.
	 * @param text the flowchart or C4 diagram, or markdown holding it in a
	 * {@code mermaid} block
	 * @param name the design's name; {@code null} or empty for the diagram's title
	 * @return the design and the report
	 * @throws ImportRefusedException when the text is not a flowchart, draws no box, or
	 * draws more boxes or arrows than a design holds parts or links
	 */
	public ImportedDesign read(String text, @Nullable String name) {
		MermaidText mermaid = MermaidText.of(text, (kind) -> FLOWCHARTS.contains(kind) || C4_DIAGRAMS.contains(kind));
		if (C4_DIAGRAMS.contains(mermaid.kind())) {
			return this.c4.read(mermaid.statements(), mermaid.title(), name);
		}
		if (!FLOWCHARTS.contains(mermaid.kind())) {
			throw new ImportRefusedException(OTHER_DIAGRAMS.contains(mermaid.kind())
					? "not a Mermaid flowchart or C4 diagram: a " + mermaid.kind()
							+ " (ArchSim reads flowchart, graph and C4 diagrams)"
					: "not a Mermaid diagram: it does not start with flowchart, graph or a C4 diagram's type");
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
