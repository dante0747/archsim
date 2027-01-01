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

import org.jspecify.annotations.Nullable;

import io.archsim.engine.imports.DiagramArrow.Direction;

/**
 * One statement of a Mermaid flowchart, read from start to end: a chain of nodes joined
 * by links ({@code a[API] -->|reads| b[(DB)] --> c}), where {@code &} joins nodes on
 * either side of a link ({@code a & b --> c}). A statement it cannot read whole gives
 * nothing.
 */
final class MermaidScanner {

	private static final Pattern ID = Pattern.compile("[\\p{L}\\p{N}_]+(?:-[\\p{L}\\p{N}_]+)*");

	private static final Pattern CLASS = Pattern.compile(":::[\\w-]+");

	private static final Pattern EDGE_ID = Pattern.compile("[\\p{L}\\p{N}_]+@(?=[-=.~<ox])");

	/** A circle or a cross ending a link, which no word goes on from. */
	private static final String END = "[xo](?![\\p{L}\\p{N}_])";

	private static final String HEAD = "(?<head>>|" + END + ")";

	/**
	 * A link's text in the line, at most 200 characters, so that no text is read twice
	 * over.
	 */
	private static final String TEXT = "\\s*(?<text>\\S.{0,200}?)\\s*";

	/**
	 * Links with their text in the line: {@code -- text -->}, {@code -. text .->},
	 * {@code == text ==>}.
	 */
	private static final List<Pattern> LINKS_WITH_TEXT = List.of(
			Pattern.compile("(?<tail><)?--(?![-.>]|" + END + ")" + TEXT + "(?:-{2,}" + HEAD + "|-{3,})"),
			Pattern.compile("(?<tail><)?-\\.(?![-.>])" + TEXT + "\\.-+" + HEAD + "?"),
			Pattern.compile("(?<tail><)?==(?![=>]|" + END + ")" + TEXT + "(?:={2,}" + HEAD + "|={3,})"));

	/** A link: its line, and its heads. */
	private static final Pattern LINK = Pattern
		.compile("(?<tail>[<ox])?(?<line>-{2,}|={2,}|-\\.+-|~{3,})" + HEAD + "?");

	/** The longest text a node's shape holds. */
	private static final int LONGEST_TEXT = 1000;

	private static final Pattern PIPE_TEXT = Pattern.compile("\\s*\\|([^|]*)\\|");

	private static final Pattern SHAPE_DATA = Pattern.compile("@\\{([^}]*)}");

	private static final Pattern SHAPE_NAME = Pattern.compile("shape\\s*:\\s*([\\w-]+)");

	private static final Pattern SHAPE_LABEL = Pattern.compile("label\\s*:\\s*\"([^\"]*)\"");

	private static final Pattern AMPERSAND = Pattern.compile("\\s*&\\s*");

	private static final Pattern SPACES = Pattern.compile("\\s*");

	private final String statement;

	private int at;

	private final List<Node> nodes = new ArrayList<>();

	private final Set<DiagramArrow> arrows = new LinkedHashSet<>();

	private MermaidScanner(String statement) {
		this.statement = statement;
	}

	/**
	 * A statement's nodes and arrows, each pair of nodes an arrow joins once.
	 * @param statement the statement
	 * @return its nodes and arrows; empty when it cannot be read whole
	 * @throws ImportRefusedException when it draws more arrows than a design holds links
	 */
	static Optional<Read> read(String statement) {
		MermaidScanner scanner = new MermaidScanner(statement.strip());
		return scanner.chain() ? Optional.of(new Read(scanner.nodes, List.copyOf(scanner.arrows))) : Optional.empty();
	}

	private boolean chain() {
		List<Node> sources = new ArrayList<>(nodeGroup());
		if (sources.isEmpty()) {
			return false;
		}
		while (!atEnd()) {
			Optional<Link> link = link();
			List<Node> targets = link.isPresent() ? nodeGroup() : List.of();
			if (targets.isEmpty()) {
				return false;
			}
			long pairs = (long) sources.size() * targets.size();
			DiagramDesign.refuseMoreArrows(MermaidImport.WHAT, this.arrows.size() + pairs);
			link.filter(Link::visible)
				.ifPresent((drawn) -> sources.forEach((source) -> targets.forEach((target) -> this.arrows
					.add(new DiagramArrow(source.id(), target.id(), drawn.text(), drawn.direction())))));
			sources.clear();
			sources.addAll(targets);
		}
		return true;
	}

	// the nodes an & joins, each once
	private List<Node> nodeGroup() {
		Map<String, Node> group = new LinkedHashMap<>();
		do {
			Optional<Node> node = node();
			if (node.isEmpty()) {
				return List.of();
			}
			group.putIfAbsent(node.get().id(), node.get());
			this.nodes.add(node.get());
		}
		while (take(AMPERSAND).isPresent());
		return List.copyOf(group.values());
	}

	private Optional<Node> node() {
		take(SPACES);
		Optional<Matcher> id = take(ID);
		if (id.isEmpty()) {
			return Optional.empty();
		}
		Node node = take(SHAPE_DATA).map((data) -> shaped(id.get().group(), data.group(1)))
			.or(() -> shape(id.get().group()))
			.orElseGet(() -> new Node(id.get().group(), null, null));
		take(CLASS);
		return Optional.of(node);
	}

	// a node shaped by @{shape: ..., label: "..."}
	private static Node shaped(String id, String data) {
		Matcher name = SHAPE_NAME.matcher(data);
		Matcher label = SHAPE_LABEL.matcher(data);
		return new Node(id, label.find() ? label.group(1) : null,
				MermaidShape.named(name.find() ? name.group(1) : null));
	}

	// a node's shape and text, the first shape whose opening and closing it is written
	// with
	private Optional<Node> shape(String id) {
		for (MermaidShape shape : MermaidShape.values()) {
			if (this.statement.startsWith(shape.opening(), this.at)) {
				Optional<Node> node = text(this.at + shape.opening().length(), shape)
					.map((text) -> new Node(id, text, shape));
				if (node.isPresent()) {
					return node;
				}
			}
		}
		return Optional.empty();
	}

	// the text after a shape's opening, quoted or up to its closing, which it moves past
	private Optional<String> text(int start, MermaidShape shape) {
		boolean quoted = this.statement.startsWith("\"", start);
		int quoteEnd = quoted ? indexWithin("\"", start + 1) : -1;
		if (quoted && quoteEnd < 0) {
			return Optional.empty();
		}
		int close = closing(shape, quoted ? quoteEnd + 1 : start);
		boolean closed = close >= 0 && (!quoted || this.statement.substring(quoteEnd + 1, close).isBlank());
		if (!closed) {
			return Optional.empty();
		}
		String text = quoted ? this.statement.substring(start + 1, quoteEnd) : this.statement.substring(start, close);
		this.at = close + shape.closings()
			.stream()
			.filter((closing) -> this.statement.startsWith(closing, close))
			.findFirst()
			.orElseThrow()
			.length();
		return Optional.of(text);
	}

	// where the first of a shape's closings is, from a point
	private int closing(MermaidShape shape, int from) {
		return shape.closings()
			.stream()
			.mapToInt((closing) -> indexWithin(closing, from))
			.filter((index) -> index >= 0)
			.min()
			.orElse(-1);
	}

	// where text is, from a point and no further than a node's longest text, so that no
	// statement is read twice over
	private int indexWithin(String text, int from) {
		return this.statement.indexOf(text, from,
				Math.min(this.statement.length(), from + LONGEST_TEXT + text.length()));
	}

	private Optional<Link> link() {
		take(SPACES);
		take(EDGE_ID);
		for (Pattern withText : LINKS_WITH_TEXT) {
			Optional<Matcher> link = take(withText);
			if (link.isPresent()) {
				return Optional.of(new Link(unquoted(link.get().group("text")), direction(link.get()), true));
			}
		}
		Optional<Matcher> link = take(LINK);
		if (link.isEmpty()) {
			return Optional.empty();
		}
		String text = take(PIPE_TEXT).map((pipe) -> unquoted(pipe.group(1).strip())).orElse("");
		return Optional.of(new Link(text, direction(link.get()), !link.get().group("line").startsWith("~")));
	}

	// a link's text without the quotes it may be written in, its entities decoded
	private static String unquoted(String text) {
		boolean quoted = text.length() > 1 && text.startsWith("\"") && text.endsWith("\"");
		return MermaidLabels.decoded(quoted ? text.substring(1, text.length() - 1) : text);
	}

	private static Direction direction(Matcher link) {
		if (link.group("head") == null) {
			return Direction.NONE;
		}
		return (link.group("tail") != null) ? Direction.BOTH : Direction.FORWARD;
	}

	private boolean atEnd() {
		take(SPACES);
		return this.at >= this.statement.length();
	}

	// the pattern where the scan is, which it moves past
	private Optional<Matcher> take(Pattern pattern) {
		Matcher matcher = pattern.matcher(this.statement).region(this.at, this.statement.length());
		if (!matcher.lookingAt()) {
			return Optional.empty();
		}
		this.at = matcher.end();
		return Optional.of(matcher);
	}

	/**
	 * A node as a statement writes it.
	 *
	 * @param id its id
	 * @param text its text; {@code null} when the statement writes its id alone
	 * @param shape its shape; {@code null} when the statement writes its id alone
	 */
	record Node(String id, @Nullable String text, @Nullable MermaidShape shape) {

	}

	/**
	 * What a statement draws.
	 *
	 * @param nodes its nodes, as written, in order
	 * @param arrows its arrows, in order
	 */
	record Read(List<Node> nodes, List<DiagramArrow> arrows) {

	}

	/**
	 * A link between nodes.
	 *
	 * @param text its text
	 * @param direction its arrowheads
	 * @param visible whether it is drawn ({@code ~~~} is not)
	 */
	private record Link(String text, Direction direction, boolean visible) {

	}

}
