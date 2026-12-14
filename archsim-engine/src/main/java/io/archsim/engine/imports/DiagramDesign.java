package io.archsim.engine.imports;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.load.ComponentFamily;
import io.archsim.model.component.ComponentRegistry;
import io.archsim.model.document.Architecture;

/**
 * A design from a diagram's boxes and arrows (ADR-0140): a part per box on the request
 * path, a link per arrow, and the report of what was read, guessed and left out. A
 * diagram's words set no number; ArchSim's own export states some, which it reads back.
 * Clients drawn are kept when they send to a part; when none is kept, clients are added
 * at the entry point.
 */
final class DiagramDesign {

	/** The most characters of a statement the report quotes. */
	private static final int LONGEST_QUOTE = 80;

	private final DesignBuilder design;

	private final ImportLog log;

	private final DiagramParts parts;

	private final String source;

	private final boolean exported;

	private final List<DiagramBox> boxes = new ArrayList<>();

	private final List<DiagramArrow> arrows = new ArrayList<>();

	/**
	 * A design to build.
	 * @param registry the component types
	 * @param source what the diagram is, such as {@code Mermaid}
	 * @param name the design's name
	 * @param exported whether the diagram is ArchSim's own export, which states every
	 * link
	 */
	DiagramDesign(ComponentRegistry registry, String source, String name, boolean exported) {
		this.design = new DesignBuilder(registry, JsonNodeFactory.instance.stringNode(name), source);
		this.log = new ImportLog(source);
		this.parts = new DiagramParts(registry);
		this.source = source;
		this.exported = exported;
	}

	/**
	 * A statement the import cannot read, as the report lists it: quoted, and cut to its
	 * first 80 characters, a character outside the BMP counted as one.
	 * @param statement the statement
	 * @return the report's line
	 */
	static String notRead(String statement) {
		String shown = (statement.codePointCount(0, statement.length()) > LONGEST_QUOTE)
				? statement.substring(0, statement.offsetByCodePoints(0, LONGEST_QUOTE)) + "…" : statement;
		return "'" + shown + "': not read";
	}

	/**
	 * Refuses a diagram that draws more boxes than a design holds parts, before it is
	 * read any further.
	 * @param diagram what the diagram is, for the refusal, such as
	 * {@code a Mermaid flowchart}
	 * @param boxes the boxes it draws so far
	 * @throws ImportRefusedException when there are more than a design holds
	 */
	static void refuseMoreBoxes(String diagram, long boxes) {
		if (boxes > Architecture.MOST_PARTS) {
			throw new ImportRefusedException(
					diagram + " with more than " + Architecture.MOST_PARTS + " boxes, the most parts a design holds");
		}
	}

	/**
	 * Refuses a diagram that draws more arrows than a design holds links, before they are
	 * drawn.
	 * @param diagram what the diagram is, for the refusal, such as
	 * {@code a Mermaid flowchart}
	 * @param arrows the arrows it draws so far
	 * @throws ImportRefusedException when there are more than a design holds
	 */
	static void refuseMoreArrows(String diagram, long arrows) {
		if (arrows > Architecture.MOST_LINKS) {
			throw new ImportRefusedException(
					diagram + " with more than " + Architecture.MOST_LINKS + " arrows, the most links a design holds");
		}
	}

	void add(DiagramBox box) {
		this.boxes.add(box);
	}

	void add(DiagramArrow arrow) {
		this.arrows.add(arrow);
	}

	/**
	 * Says the diagram holds something the design leaves out.
	 * @param line what, and why
	 */
	void ignored(String line) {
		this.log.ignored(line);
	}

	/**
	 * The design and its report.
	 * @return the design, not yet validated, and the report
	 */
	ImportedDesign build() {
		Map<String, String> partIds = addParts(readings());
		DiagramLinks links = new DiagramLinks(this.design, this.log, this.exported);
		for (DiagramArrow arrow : this.arrows) {
			String from = partIds.get(arrow.from());
			String to = partIds.get(arrow.to());
			if (from != null && to != null) {
				links.add(arrow, from, to);
			}
		}
		if (links.assumedRequestTypes() && !this.exported) {
			this.log.guessed("links carry reads and writes: the diagram does not say which");
		}
		if (this.exported) {
			new ImportFinish(this.design, this.log).finishAsDrawn();
		}
		else {
			new ImportFinish(this.design, this.log).finish();
		}
		boolean clients = this.design.nodes()
			.stream()
			.anyMatch((node) -> this.design.kind(node.path("id").stringValue()) == ComponentFamily.TRAFFIC);
		if (!clients) {
			new EntryPoint(this.design, this.log, Set.of()).addClients(List.of());
		}
		return new ImportedDesign(this.design.document(), this.log.report());
	}

	/**
	 * What each box is, clients that send to no part left out.
	 * @return each box's reading, by its id
	 */
	private Map<String, PartReading> readings() {
		Map<String, PartReading> readings = new LinkedHashMap<>();
		this.boxes.forEach((box) -> readings.put(box.id(), this.parts.read(box)));
		for (DiagramBox box : this.boxes) {
			PartReading reading = Objects.requireNonNull(readings.get(box.id()));
			if (isClient(reading) && this.arrows.stream()
				.noneMatch((arrow) -> arrow.from().equals(box.id()) && sendsTo(readings.get(arrow.to())))) {
				readings.put(box.id(), PartReading.leftOut("'" + box.label() + "' sends to no part"));
			}
		}
		return readings;
	}

	// a forward arrow's head that clients may send to
	private boolean sendsTo(@Nullable PartReading target) {
		return target != null && target.type() != null && !isClient(target);
	}

	private boolean isClient(PartReading reading) {
		return reading.type() != null && this.parts.family(reading.type()) == ComponentFamily.TRAFFIC;
	}

	/**
	 * Adds a part per box read as one.
	 * @param readings what each box is, by its id
	 * @return each part's id, by its box's
	 */
	private Map<String, String> addParts(Map<String, PartReading> readings) {
		Map<String, String> partIds = new HashMap<>();
		for (DiagramBox box : this.boxes) {
			PartReading reading = Objects.requireNonNull(readings.get(box.id()));
			String type = reading.type();
			if (type == null) {
				this.log.ignored(box.id() + ": " + reading.why());
				continue;
			}
			String partId = this.design.uniqueId(box.id());
			partIds.put(box.id(), partId);
			ObjectNode config = (box.exported() != null) ? box.exported().deepCopy()
					: JsonNodeFactory.instance.objectNode();
			if (reading.technology() != null) {
				config.put("technology", reading.technology());
			}
			if (!reading.serverless().isEmpty()) {
				config.put("platform", "serverless");
			}
			report(box, this.design.add(partId, type, box.label(), config), reading);
		}
		return partIds;
	}

	// the report's line on a part: mapped from ArchSim's export, else guessed
	private void report(DiagramBox box, ObjectNode part, PartReading reading) {
		String partId = part.path("id").stringValue();
		String type = this.design.registry().find(part.path("type").stringValue()).orElseThrow().displayName()
				+ ((reading.technology() != null) ? " (" + reading.technology() + ")" : "");
		if (box.exported() != null) {
			List<String> settings = new ArrayList<>();
			part.path("config")
				.properties()
				.stream()
				.filter((setting) -> setting.getValue().isNumber())
				.forEach((setting) -> settings.add(setting.getKey() + " " + setting.getValue()));
			this.log.mapped(partId + ": " + type + ", from ArchSim's " + this.source + " export"
					+ (settings.isEmpty() ? "" : "; " + String.join(", ", settings)));
			return;
		}
		this.log.guessed(partId + ": " + type + ", because " + reading.why());
		if (!reading.serverless().isEmpty()) {
			this.log.guessed(partId + ": serverless, because '" + box.text() + "' says " + reading.serverless());
		}
	}

	/**
	 * The text a name may be: the name given, else the diagram's, else what it is
	 * imported from.
	 * @param given the name given; {@code null} or empty for none
	 * @param diagrams the diagram's title; empty for none
	 * @param source what the diagram is
	 * @return the name
	 */
	static String name(@Nullable String given, String diagrams, String source) {
		if (given != null && !given.isEmpty()) {
			return given;
		}
		return diagrams.isEmpty() ? "Imported from " + source : diagrams;
	}

}
