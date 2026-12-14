package io.archsim.engine.imports;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import io.archsim.engine.imports.DiagramArrow.Direction;
import io.archsim.engine.load.ComponentFamily;

/**
 * A C4 model diagram read as boxes and arrows (ADR-0140), in C4-PlantUML's macros, which
 * Mermaid's C4 diagrams share: {@code Person}, {@code System}, {@code Container} and
 * {@code Component}, with their {@code Db}, {@code Queue} and {@code _Ext} forms, are
 * boxes; {@code Rel} and its directions are arrows, {@code Rel_Back} drawn from its
 * second element to its first and {@code BiRel} both ways; boundaries and deployment
 * nodes are groups. Layout and styling are skipped; a statement it cannot read is listed
 * as ignored.
 */
final class C4Diagram {

	/** What the import reads, in the words of a refusal. */
	static final String WHAT = "a C4 diagram";

	/** A macro on a stripped line, which a boundary's opening brace may follow. */
	private static final Pattern MACRO = Pattern.compile("(?<macro>[A-Za-z_]+)\\s*\\((?<arguments>.*)\\)(?:\\s*\\{)?");

	private static final Pattern ELEMENT = Pattern
		.compile("(?<kind>Person|System|Container|Component)(?<shape>Db|Queue)?(?<external>_Ext)?");

	private static final Pattern GROUP = Pattern
		.compile("(Enterprise_|System_|Container_)?Boundary|Deployment_Node(_L|_R)?|Node(_L|_R)?");

	private static final Pattern RELATION = Pattern
		.compile("(?<both>Bi)?Rel(?<index>Index)?(?<back>_Back)?(_Neighbor|_U|_Up|_D|_Down|_L|_Left|_R|_Right)?");

	/** The macros that draw nothing: layout, styling, tags and properties. */
	private static final Pattern DRAWS_NOTHING = Pattern.compile("Lay_\\w+|LAYOUT_\\w+|SHOW_\\w+|HIDE_\\w+|Add\\w*Tag"
			+ "|AddProperty|Update\\w*(?:Style|Config)|Set\\w*Header|Without\\w*Header");

	/** The lines that draw nothing: PlantUML's directives, a diagram's type, braces. */
	private static final Pattern NOT_DRAWING = Pattern
		.compile("@startuml.*|@enduml|!.*|skinparam.*|C4(?:Context|Container|Component|Dynamic|Deployment)|[{}]");

	private static final Pattern TITLE = Pattern.compile("title\\s+(.+)");

	private static final Map<String, ComponentFamily> SHAPES = Map.of("Db", ComponentFamily.DATABASE, "Queue",
			ComponentFamily.MESSAGING);

	private final Map<String, DiagramBox> boxes = new LinkedHashMap<>();

	private final Set<DiagramArrow> arrows = new LinkedHashSet<>();

	private final List<String> ignored = new ArrayList<>();

	/** The boundaries' aliases, which a relation may name. */
	private final Set<String> groups = new HashSet<>();

	private String title = "";

	private C4Diagram() {
	}

	/**
	 * A C4 diagram's boxes and arrows.
	 * @param statements its statements, one per line, comments left out
	 * @return what it draws
	 */
	static C4Diagram read(List<String> statements) {
		C4Diagram diagram = new C4Diagram();
		for (String statement : statements) {
			if (!statement.isBlank()) {
				diagram.statement(statement.strip());
				DiagramDesign.refuseMoreBoxes(WHAT, diagram.boxes.size());
				DiagramDesign.refuseMoreArrows(WHAT, diagram.arrows.size());
			}
		}
		return diagram;
	}

	/**
	 * Whether a text holds a C4 element.
	 * @param text the text
	 * @return {@code true} when a line of it is a {@code Person}, {@code System},
	 * {@code Container} or {@code Component} macro
	 */
	static boolean drawsElements(String text) {
		return text.lines().map(String::strip).anyMatch((line) -> {
			Matcher macro = MACRO.matcher(line);
			return macro.matches() && ELEMENT.matcher(macro.group("macro")).matches();
		});
	}

	/**
	 * The title the diagram gives itself.
	 * @return its {@code title} statement's text; empty for none
	 */
	String title() {
		return this.title;
	}

	/**
	 * Hands its boxes, arrows and what it leaves out to a design.
	 * @param design the design
	 */
	void into(DiagramDesign design) {
		this.boxes.values().forEach(design::add);
		for (DiagramArrow arrow : this.arrows) {
			Optional<String> missing = Stream.of(arrow.from(), arrow.to())
				.filter((alias) -> !this.boxes.containsKey(alias))
				.findFirst();
			if (missing.isPresent()) {
				design.ignored("relation " + arrow.from() + " -> " + arrow.to() + ": " + missing.get()
						+ (this.groups.contains(missing.get()) ? " is a group, not a part" : " is not an element"));
			}
			else {
				design.add(arrow);
			}
		}
		this.ignored.forEach(design::ignored);
	}

	/**
	 * Whether it draws no element.
	 * @return {@code true} for a diagram of no person, system, container or component
	 */
	boolean isEmpty() {
		return this.boxes.isEmpty();
	}

	private void statement(String statement) {
		Matcher titled = TITLE.matcher(statement);
		if (titled.matches() && this.title.isEmpty()) {
			this.title = C4Arguments.unquoted(titled.group(1));
			return;
		}
		Matcher macro = MACRO.matcher(statement);
		if (!macro.matches()) {
			if (!NOT_DRAWING.matcher(statement).matches()) {
				this.ignored.add(DiagramDesign.notRead(statement));
			}
			return;
		}
		macro(statement, macro.group("macro"), C4Arguments.of(macro.group("arguments")));
	}

	// a macro: an element, a relation or a group, else one that draws nothing or is not
	// read
	private void macro(String statement, String name, C4Arguments arguments) {
		Matcher element = ELEMENT.matcher(name);
		Matcher relation = RELATION.matcher(name);
		if (element.matches()) {
			element(name, element, arguments);
		}
		else if (relation.matches()) {
			relation(relation, arguments);
		}
		else if (GROUP.matcher(name).matches()) {
			arguments.at(0).ifPresent(this.groups::add);
			this.ignored.add("boundary '" + arguments.at(1).orElse(name) + "': a group, not a part");
		}
		else if (!DRAWS_NOTHING.matcher(name).matches()) {
			this.ignored.add(DiagramDesign.notRead(statement));
		}
	}

	private void element(String name, Matcher element, C4Arguments arguments) {
		Optional<String> alias = arguments.at(0);
		if (alias.isEmpty()) {
			this.ignored.add("'" + name + "' without an alias: not read");
			return;
		}
		String kind = element.group("kind");
		boolean person = "Person".equals(kind);
		// a container's or a component's third argument is its technology; a system's is
		// its description
		boolean technologyThird = "Container".equals(kind) || "Component".equals(kind);
		String technology = arguments.named("techn")
			.or(() -> arguments.named("type"))
			.or(() -> technologyThird ? arguments.at(2) : Optional.empty())
			.orElse("");
		ComponentFamily family = person ? ComponentFamily.TRAFFIC
				: Optional.ofNullable(element.group("shape")).map(SHAPES::get).orElse(null);
		boolean external = !person && element.group("external") != null;
		String label = arguments.at(1).orElse(alias.get());
		this.boxes.putIfAbsent(alias.get(),
				new DiagramBox(alias.get(), label, technology, family, external, "a C4 " + name, null));
	}

	private void relation(Matcher relation, C4Arguments arguments) {
		int first = (relation.group("index") != null) ? 1 : 0;
		Optional<String> from = arguments.at(first);
		Optional<String> to = arguments.at(first + 1);
		if (from.isEmpty() || to.isEmpty()) {
			this.ignored.add("a relation without both ends: not read");
			return;
		}
		String label = arguments.at(first + 2).orElse("");
		if (relation.group("both") != null) {
			this.arrows.add(new DiagramArrow(from.get(), to.get(), label, Direction.BOTH));
		}
		else if (relation.group("back") != null) {
			this.arrows.add(new DiagramArrow(to.get(), from.get(), label, Direction.FORWARD));
		}
		else {
			this.arrows.add(new DiagramArrow(from.get(), to.get(), label, Direction.FORWARD));
		}
	}

	/**
	 * A macro's arguments: positional, quoted or not, and named ({@code $techn="Java"}).
	 *
	 * @param positional the positional arguments, in order, unquoted
	 * @param named the named arguments, by name without its {@code $}, unquoted
	 */
	record C4Arguments(List<String> positional, Map<String, String> named) {

		private static final Pattern NAMED = Pattern.compile("\\$(?<name>\\w+)\\s*=\\s*(?<value>.*)", Pattern.DOTALL);

		C4Arguments {
			positional = List.copyOf(positional);
			named = Map.copyOf(named);
		}

		/**
		 * The arguments a macro is called with.
		 * @param text what is between its parentheses
		 * @return the arguments
		 */
		static C4Arguments of(String text) {
			List<String> positional = new ArrayList<>();
			Map<String, String> named = new HashMap<>();
			for (String argument : split(text)) {
				Matcher name = NAMED.matcher(argument);
				if (name.matches()) {
					named.put(name.group("name"), unquoted(name.group("value").strip()));
				}
				else {
					positional.add(unquoted(argument));
				}
			}
			return new C4Arguments(positional, named);
		}

		Optional<String> at(int index) {
			return (index < this.positional.size())
					? Optional.of(this.positional.get(index)).filter((argument) -> !argument.isEmpty())
					: Optional.empty();
		}

		Optional<String> named(String name) {
			return Optional.ofNullable(this.named.get(name)).filter((argument) -> !argument.isEmpty());
		}

		// the arguments, split at commas outside quotes, each stripped
		private static List<String> split(String text) {
			List<String> arguments = new ArrayList<>();
			boolean quoted = false;
			int start = 0;
			for (int i = 0; i < text.length(); i++) {
				char character = text.charAt(i);
				quoted ^= character == '"';
				if (character == ',' && !quoted) {
					arguments.add(text.substring(start, i).strip());
					start = i + 1;
				}
			}
			arguments.add(text.substring(start).strip());
			return arguments;
		}

		static String unquoted(String text) {
			boolean quoted = text.length() > 1 && text.startsWith("\"") && text.endsWith("\"");
			return MermaidLabels.decoded(quoted ? text.substring(1, text.length() - 1) : text).strip();
		}

	}

}
