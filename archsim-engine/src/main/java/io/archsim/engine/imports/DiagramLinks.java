package io.archsim.engine.imports;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;

import io.archsim.engine.imports.DiagramArrow.Direction;
import io.archsim.engine.load.ComponentFamily;
import io.archsim.engine.roundtrip.ExportedLink;

/**
 * The links a diagram's arrows make (ADR-0140). An arrow is a call from its tail to its
 * head. A line without an arrowhead, a two-way arrow, an arrow out of a part that calls
 * nothing (a database), and an arrow out of a cache to anything but what fills its misses
 * (a store, a CDN's origin, or, in ArchSim's export, a part its arrow says {@code miss}
 * to) are suggested instead; an arrow into clients is left out. A cache's link leaves
 * from its miss port and carries reads. In ArchSim's own export, and only there, a label
 * ({@code reads}, {@code writes}, {@code miss}, {@code 300ms}) sets the link's request
 * types and timeout: a person's words set no number.
 */
final class DiagramLinks {

	/** What a cache's misses may go to, besides a CDN's origin. */
	private static final Set<ComponentFamily> MISSES_GO_TO = Set.of(ComponentFamily.DATABASE, ComponentFamily.CACHE,
			ComponentFamily.EXTERNAL);

	/** What a cache's link carries: the reads that fill its misses. */
	private static final List<String> MISSES_CARRY = List.of("read");

	private final DesignBuilder design;

	private final ImportLog log;

	private final boolean exported;

	private boolean assumed;

	/**
	 * Links a design's parts.
	 * @param design the design, its parts added
	 * @param log the report
	 * @param exported whether the diagram is ArchSim's own export, whose labels state
	 * what a link carries and its timeout
	 */
	DiagramLinks(DesignBuilder design, ImportLog log, boolean exported) {
		this.design = design;
		this.log = log;
		this.exported = exported;
	}

	/**
	 * Links two parts as an arrow between their boxes says, or suggests the link.
	 * @param arrow the arrow
	 * @param source the part at its tail
	 * @param target the part at its head
	 */
	void add(DiagramArrow arrow, String source, String target) {
		if (source.equals(target)) {
			this.log.ignored("arrow " + source + " -> " + target + ": a part does not call itself");
		}
		else if (arrow.direction() == Direction.NONE) {
			this.log.suggested(source, target, "a line without an arrowhead: confirm who calls whom");
		}
		else if (arrow.direction() == Direction.BOTH) {
			this.log.suggested(source, target, "a two-way arrow: confirm who calls whom");
		}
		else {
			call(this.exported ? LinkLabel.of(arrow.label()) : LinkLabel.NONE, source, target);
		}
	}

	/**
	 * Whether a link carries reads and writes because its arrow does not say which.
	 * @return {@code true} once one does
	 */
	boolean assumedRequestTypes() {
		return this.assumed;
	}

	private void call(LinkLabel label, String source, String target) {
		ComponentFamily from = this.design.kind(source);
		if (this.design.kind(target) == ComponentFamily.TRAFFIC) {
			this.log.ignored("arrow " + source + " -> " + target + ": clients only send requests");
		}
		else if (from == ComponentFamily.DATABASE) {
			suggestBack(source, target, "a database calls nothing");
		}
		else if (from == ComponentFamily.CACHE && !label.miss() && !fillsMisses(source, target)) {
			suggestBack(source, target, "a cache calls only what fills its misses");
		}
		else {
			link(label, source, target);
		}
	}

	// a link as its label says; a cache's reads what fills its misses
	private void link(LinkLabel label, String source, String target) {
		boolean fromCache = this.design.kind(source) == ComponentFamily.CACHE;
		List<String> carries = fromCache ? MISSES_CARRY : label.carries();
		if (!this.design.link(source, new ExportedLink(target, fromCache ? LinkLabel.MISS : null, carries, Map.of()))) {
			if (!this.design.callees(source, null).contains(target)) {
				suggestBack(source, target, source + " calls nothing");
			}
			return;
		}
		this.assumed |= carries == null;
		BigDecimal timeout = label.timeoutMs();
		if (timeout == null) {
			this.log.mapped("arrow " + source + " -> " + target);
			return;
		}
		this.design.edge(source, target)
			.ifPresent((edge) -> edge.withObjectProperty("config")
				.set("timeoutMs", JsonNodeFactory.instance.numberNode(timeout)));
		this.log.mapped("arrow " + source + " -> " + target + ": timeoutMs " + timeout.toPlainString());
	}

	private boolean fillsMisses(String cache, String target) {
		@Nullable String technology = this.design.node(cache)
			.map((node) -> node.path("config").path("technology").asString(null))
			.orElse(null);
		return "cdn".equals(technology) || MISSES_GO_TO.contains(this.design.kind(target));
	}

	// a call the other way than an arrow is drawn
	private void suggestBack(String drawnFrom, String drawnTo, String why) {
		this.log.suggested(drawnTo, drawnFrom, "drawn from " + drawnFrom + " to " + drawnTo + ", but " + why
				+ ": confirm " + drawnTo + " calls " + drawnFrom);
	}

	/**
	 * What an arrow's label says of its link, in the words ArchSim's export writes.
	 *
	 * @param carries the request types it carries; {@code null} when it does not say
	 * @param miss whether it carries a cache's misses
	 * @param timeoutMs its timeout; {@code null} when it does not say
	 */
	private record LinkLabel(@Nullable List<String> carries, boolean miss, @Nullable BigDecimal timeoutMs) {

		static final String MISS = "miss";

		/** A label that says nothing of its link. */
		static final LinkLabel NONE = new LinkLabel(null, false, null);

		private static final Pattern EXPORTED = Pattern
			.compile("(?<carries>reads|writes|miss)?\\s*(?:(?<timeout>\\d{1,9}(?:\\.\\d{1,6})?)ms)?");

		/**
		 * What a label says.
		 * @param label the label
		 * @return what it says; nothing for a label in other words
		 */
		static LinkLabel of(String label) {
			Matcher stated = EXPORTED.matcher(label.strip());
			if (label.isBlank() || !stated.matches()) {
				return NONE;
			}
			String carries = stated.group("carries");
			String timeout = stated.group("timeout");
			boolean miss = MISS.equals(carries);
			List<String> types = (carries != null && !miss) ? List.of(carries.substring(0, carries.length() - 1))
					: null;
			return new LinkLabel(types, miss, (timeout != null) ? new BigDecimal(timeout) : null);
		}

	}

}
