package io.archsim.engine.imports;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import io.archsim.engine.load.ComponentFamily;

/**
 * The shapes of a Mermaid flowchart's nodes, in the order their openings are tried (the
 * longer first), with the kind of part each stands for in ArchSim's own export. In a
 * diagram a person drew, only a cylinder says what a box is: a database.
 */
enum MermaidShape {

	/** {@code (((text)))}. */
	DOUBLE_CIRCLE("(((%s)))", "", ComponentFamily.OTHER),

	/** {@code ((text))}. */
	CIRCLE("((%s))", "", ComponentFamily.OTHER),

	/** {@code ([text])}: a cache in ArchSim's export. */
	STADIUM("([%s])", "", ComponentFamily.CACHE),

	/** {@code [[text]]}: a service in ArchSim's export. */
	SUBROUTINE("[[%s]]", "", ComponentFamily.COMPUTE),

	/** {@code [(text)]}: a database. */
	CYLINDER("[(%s)]", "", ComponentFamily.DATABASE),

	/** {@code {{text}}}: a load balancer in ArchSim's export. */
	HEXAGON("{{%s}}", "", ComponentFamily.NETWORK),

	/** {@code [/text/]} or {@code [/text\]}: clients in ArchSim's export. */
	LEAN_RIGHT("[/%s/]", "[/%s\\]", ComponentFamily.TRAFFIC),

	/** {@code [\text\]} or {@code [\text/]}. */
	LEAN_LEFT("[\\%s\\]", "[\\%s/]", ComponentFamily.OTHER),

	/** {@code (text)}: a third party in ArchSim's export. */
	ROUNDED("(%s)", "", ComponentFamily.EXTERNAL),

	/** {@code [text]}: a part of another kind in ArchSim's export. */
	RECTANGLE("[%s]", "", ComponentFamily.OTHER),

	/** {@code {text}}. */
	RHOMBUS("{%s}", "", ComponentFamily.OTHER),

	/** {@code >text]}: a queue in ArchSim's export. */
	ASYMMETRIC(">%s]", "", ComponentFamily.MESSAGING);

	/** The shapes {@code @{shape: ...}} names that stand for a kind of part. */
	private static final Map<String, MermaidShape> NAMED = Map.ofEntries(Map.entry("cyl", CYLINDER),
			Map.entry("cylinder", CYLINDER), Map.entry("database", CYLINDER), Map.entry("db", CYLINDER),
			Map.entry("lin-cyl", CYLINDER), Map.entry("lined-cylinder", CYLINDER), Map.entry("disk", CYLINDER),
			Map.entry("disk-storage", CYLINDER), Map.entry("stadium", STADIUM), Map.entry("pill", STADIUM),
			Map.entry("subproc", SUBROUTINE), Map.entry("subroutine", SUBROUTINE), Map.entry("hex", HEXAGON),
			Map.entry("hexagon", HEXAGON), Map.entry("circle", CIRCLE), Map.entry("circ", CIRCLE),
			Map.entry("rounded", ROUNDED));

	/** Where the text goes in the shape's drawing. */
	private static final String TEXT = "%s";

	private final String drawing;

	/** Another drawing of the shape, with another closing; empty for none. */
	private final String alsoDrawn;

	private final ComponentFamily exported;

	MermaidShape(String drawing, String alsoDrawn, ComponentFamily exported) {
		this.drawing = drawing;
		this.alsoDrawn = alsoDrawn;
		this.exported = exported;
	}

	/**
	 * What the shape opens with, before its text.
	 * @return the opening, such as {@code [(}
	 */
	String opening() {
		return this.drawing.substring(0, this.drawing.indexOf(TEXT));
	}

	/**
	 * What the shape may close with, after its text.
	 * @return the closings, such as {@code )]}
	 */
	List<String> closings() {
		String closing = this.drawing.substring(this.drawing.indexOf(TEXT) + TEXT.length());
		if (this.alsoDrawn.isEmpty()) {
			return List.of(closing);
		}
		return List.of(closing, this.alsoDrawn.substring(this.alsoDrawn.indexOf(TEXT) + TEXT.length()));
	}

	/**
	 * The kind of part the shape stands for in ArchSim's export.
	 * @return the kind
	 */
	ComponentFamily exported() {
		return this.exported;
	}

	/**
	 * The kind of part the shape says a box a person drew is.
	 * @return a database for a cylinder; empty for any other shape
	 */
	Optional<ComponentFamily> drawn() {
		return (this == CYLINDER) ? Optional.of(ComponentFamily.DATABASE) : Optional.empty();
	}

	/**
	 * The shape {@code @{shape: name}} gives a node.
	 * @param name the name
	 * @return the shape it stands for; a rectangle for any other
	 */
	static MermaidShape named(@Nullable String name) {
		return (name != null) ? NAMED.getOrDefault(name.strip().toLowerCase(Locale.ROOT), RECTANGLE) : RECTANGLE;
	}

}
