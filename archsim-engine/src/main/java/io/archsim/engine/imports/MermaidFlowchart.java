package io.archsim.engine.imports;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.archsim.engine.imports.MermaidScanner.Node;

/**
 * A Mermaid flowchart read as boxes and arrows (ADR-0140): each node a box, labelled by
 * the first line of its text, its further lines saying what it runs; each link an arrow.
 * Subgraphs are groups, not parts; styling is skipped; a statement it cannot read is
 * listed as ignored. In ArchSim's own export each shape is a kind of part and each
 * caption states the part's technology and size.
 */
final class MermaidFlowchart {

	private static final String DRAWN_AS_A_CYLINDER = "drawn as a cylinder";

	/** The statements that draw nothing: the end of a group, styling, accessibility. */
	private static final Set<String> DRAW_NOTHING = Set.of("end", "direction", "classDef", "class", "style",
			"linkStyle", "click", "accTitle", "accDescr");

	private static final Pattern KEYWORD = Pattern.compile("([A-Za-z]+)(?:\\s|:|$)");

	private static final Pattern GROUP_WITH_TITLE = Pattern.compile("([\\p{L}\\p{N}_-]+)\\s*\\[(.*)]");

	private static final String SUBGRAPH = "subgraph";

	private final boolean exported;

	private final Map<String, Node> nodes = new LinkedHashMap<>();

	private final Set<DiagramArrow> arrows = new LinkedHashSet<>();

	/** Each group's title, by its id; a group without an id has none. */
	private final Map<String, String> groups = new LinkedHashMap<>();

	private final List<String> ignored = new ArrayList<>();

	private MermaidFlowchart(boolean exported) {
		this.exported = exported;
	}

	/**
	 * A flowchart's boxes and arrows.
	 * @param text the flowchart
	 * @return what it draws
	 */
	static MermaidFlowchart read(MermaidText text) {
		MermaidFlowchart chart = new MermaidFlowchart(text.exported());
		text.statements().forEach(chart::statement);
		return chart;
	}

	/**
	 * Whether it draws no box.
	 * @return {@code true} for a chart of no node but its groups
	 */
	boolean isEmpty() {
		return this.nodes.values().stream().noneMatch(this::isBox);
	}

	/**
	 * Hands its boxes, arrows and what it leaves out to a design.
	 * @param design the design
	 */
	void into(DiagramDesign design) {
		this.nodes.values().stream().filter(this::isBox).map(this::box).forEach(design::add);
		for (DiagramArrow arrow : this.arrows) {
			Optional<String> group = List.of(arrow.from(), arrow.to()).stream().filter(this::isGroup).findFirst();
			if (group.isPresent()) {
				design.ignored(
						"arrow " + arrow.from() + " -> " + arrow.to() + ": " + group.get() + " is a group, not a part");
			}
			else {
				design.add(arrow);
			}
		}
		this.ignored.forEach(design::ignored);
	}

	private void statement(String statement) {
		Matcher keyword = KEYWORD.matcher(statement);
		String first = keyword.lookingAt() ? keyword.group(1) : "";
		if (first.equals(SUBGRAPH)) {
			group(statement.substring(SUBGRAPH.length()).strip());
			return;
		}
		if (DRAW_NOTHING.contains(first)) {
			return;
		}
		MermaidScanner.read(statement).ifPresentOrElse((read) -> {
			read.nodes().forEach((node) -> this.nodes.merge(node.id(), node, MermaidFlowchart::described));
			this.arrows.addAll(read.arrows());
			DiagramDesign.refuseMoreBoxes(MermaidImport.WHAT, this.nodes.size());
			DiagramDesign.refuseMoreArrows(MermaidImport.WHAT, this.arrows.size());
		}, () -> this.ignored.add(DiagramDesign.notRead(statement)));
	}

	// a node written again: its text the last one given
	private static Node described(Node before, Node again) {
		return (again.text() != null) ? again : before;
	}

	private void group(String declared) {
		Matcher titled = GROUP_WITH_TITLE.matcher(declared);
		String title;
		if (titled.matches()) {
			title = unquoted(titled.group(2).strip());
			this.groups.put(titled.group(1), title);
		}
		else {
			title = unquoted(declared);
			this.groups.put(title, title);
		}
		this.ignored.add("subgraph '" + MermaidLabels.decoded(title) + "': a group, not a part");
	}

	private static String unquoted(String text) {
		boolean quoted = text.length() > 1 && text.startsWith("\"") && text.endsWith("\"");
		return quoted ? text.substring(1, text.length() - 1) : text;
	}

	private boolean isGroup(String id) {
		Node node = this.nodes.get(id);
		return this.groups.containsKey(id) && (node == null || node.text() == null);
	}

	private boolean isBox(Node node) {
		return !isGroup(node.id());
	}

	private DiagramBox box(Node node) {
		String text = (node.text() != null) ? node.text() : node.id();
		MermaidShape shape = node.shape();
		if (this.exported && shape != null) {
			return ExportedCaptions.box(node.id(), MermaidLabels.decoded(text), shape);
		}
		List<String> lines = MermaidLabels.lines(text);
		String label = lines.isEmpty() ? node.id() : lines.get(0);
		String technology = String.join(" ", lines.subList(Math.min(1, lines.size()), lines.size()));
		DiagramBox box = DiagramBox.plain(node.id(), label, technology);
		return Optional.ofNullable(shape)
			.flatMap(MermaidShape::drawn)
			.map((drawn) -> box.drawnAs(drawn, DRAWN_AS_A_CYLINDER))
			.orElse(box);
	}

}
