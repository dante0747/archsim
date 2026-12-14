package io.archsim.engine.imports;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import io.archsim.engine.imports.DiagramWords.Found;
import io.archsim.engine.load.ComponentFamily;
import io.archsim.model.component.ComponentRegistry;

/**
 * What each box of a diagram is (ADR-0140), taken in order from: the kind the diagram
 * draws it as (a person, a cylinder, a C4 {@code Db} or {@code Queue}), a store of
 * another kind its words name included (a cylinder naming Redis is a cache); the
 * infrastructure its words name; words of what is not on the request path; a C4 element
 * outside the design; and the kind its words say. A box nothing names is a service. A
 * language names a service's technology, never its type. A role ({@code consumer},
 * {@code backend}) beside named infrastructure makes a service that uses it, and after a
 * kind's word makes a service too ({@code Users service}, but {@code Admin users} are
 * clients). Words in parentheses say what a box runs, not what it is called. ArchSim's
 * own export states each part's kind exactly.
 */
final class DiagramParts {

	private static final String SERVICE = "service";

	/** The part type of each kind of part a diagram draws. */
	private static final Map<ComponentFamily, String> TYPES = Map.of(ComponentFamily.TRAFFIC, "traffic_source",
			ComponentFamily.NETWORK, "load_balancer", ComponentFamily.COMPUTE, SERVICE, ComponentFamily.CACHE, "cache",
			ComponentFamily.DATABASE, "database", ComponentFamily.MESSAGING, "message_queue", ComponentFamily.EXTERNAL,
			"external_api");

	/**
	 * The kinds of store a diagram draws, which a store of another kind it names
	 * overrules.
	 */
	private static final Set<ComponentFamily> STORES = Set.of(ComponentFamily.DATABASE, ComponentFamily.CACHE,
			ComponentFamily.MESSAGING);

	/** The kinds of part a role beside their technology makes a service that uses it. */
	private static final Set<ComponentFamily> USED_BY_ROLES = Set.of(ComponentFamily.DATABASE, ComponentFamily.CACHE,
			ComponentFamily.MESSAGING, ComponentFamily.NETWORK, ComponentFamily.TRAFFIC);

	private static final Pattern IN_PARENTHESES = Pattern.compile("\\([^()]*\\)");

	private final ComponentRegistry registry;

	/**
	 * Reads boxes as parts of a registry's types.
	 * @param registry the component types
	 */
	DiagramParts(ComponentRegistry registry) {
		this.registry = registry;
	}

	/**
	 * What a box is.
	 * @param box the box
	 * @return its part, or why it is left out
	 */
	PartReading read(DiagramBox box) {
		if (box.exported() != null) {
			return exported(box);
		}
		if (box.family() == ComponentFamily.TRAFFIC) {
			return client(box.text(), "it is " + box.drawnAs());
		}
		PartReading reading = drawnStore(box).or(() -> named(box))
			.or(() -> offPath(box))
			.or(() -> drawnOutside(box))
			.or(() -> kind(box))
			.orElseGet(() -> unnamed(box));
		if (!SERVICE.equals(reading.type())) {
			return reading;
		}
		return DiagramWords.serverless(box.text())
			.map((words) -> reading.runningServerless(words.words()))
			.orElse(reading);
	}

	/**
	 * The family of a part type.
	 * @param type the type
	 * @return its family
	 */
	ComponentFamily family(String type) {
		return ComponentFamily.of(type, this.registry);
	}

	// a box drawn as a store: that store, or the store of another kind its words name
	private Optional<PartReading> drawnStore(DiagramBox box) {
		ComponentFamily drawn = box.family();
		if (drawn == null || !STORES.contains(drawn)) {
			return Optional.empty();
		}
		String text = box.text();
		String why = "it is " + box.drawnAs();
		Optional<Found> store = DiagramWords.technology(text, (type) -> family(type) == drawn)
			.or(() -> DiagramWords.technology(text, (type) -> STORES.contains(family(type))))
			.or(() -> DiagramWords.technologyOf(text, typeOf(drawn)::equals));
		return Optional.of(store
			.map((named) -> PartReading.part(named.type(), named.technology(),
					why + " and '" + text + "' names " + named.words()))
			.orElseGet(() -> PartReading.part(typeOf(drawn), null, why)));
	}

	// the infrastructure, third party or client a box's words name; a service using it
	// when a role stands beside
	private Optional<PartReading> named(DiagramBox box) {
		Predicate<String> notAService = (type) -> !SERVICE.equals(type);
		String text = box.text();
		Optional<Found> found = DiagramWords.technology(box.technology(), notAService)
			.or(() -> DiagramWords.technology(text, notAService));
		if (found.isEmpty()) {
			return Optional.empty();
		}
		Found named = found.get();
		Optional<Found> role = DiagramWords.role(head(box));
		if (role.isPresent() && USED_BY_ROLES.contains(family(named.type()))) {
			return Optional.of(service(text, "'" + text + "' names " + named.words() + " beside '" + role.get().words()
					+ "': a service that uses it"));
		}
		return Optional.of(PartReading.part(named.type(), named.technology(), "'" + text + "' names " + named.words()));
	}

	// monitoring, logging or CI, unless a role or a kind follows its word (Logging API,
	// Order logs DB)
	private Optional<PartReading> offPath(DiagramBox box) {
		String head = head(box);
		return DiagramWords.offPath(head)
			.filter((off) -> roleAfter(head, off).isEmpty())
			.filter((off) -> DiagramWords.kind(head).filter((kind) -> kind.start() >= off.end()).isEmpty())
			.map((off) -> PartReading.leftOut("'" + box.text() + "' is " + off.type() + ", not on the request path"));
	}

	private Optional<PartReading> drawnOutside(DiagramBox box) {
		if (!box.external()) {
			return Optional.empty();
		}
		return Optional.of(external(box.text(), "it is " + box.drawnAs() + ", outside the design"));
	}

	// the kind a box's words say
	private Optional<PartReading> kind(DiagramBox box) {
		String head = head(box);
		return DiagramWords.kind(head).or(() -> DiagramWords.kind(box.text())).map((kind) -> kind(box, head, kind));
	}

	// the kind of part a word says, or a service when a role follows the word
	private PartReading kind(DiagramBox box, String head, Found kind) {
		String text = box.text();
		String says = "'" + text + "' says " + kind.words();
		ComponentFamily family = family(kind.type());
		Optional<Found> role = roleAfter(head, kind);
		if (role.isPresent() && family != ComponentFamily.EXTERNAL) {
			return service(text, "'" + text + "' says " + role.get().words());
		}
		return switch (family) {
			case TRAFFIC -> client(text, says);
			case EXTERNAL -> external(text, says);
			default -> PartReading.part(kind.type(),
					DiagramWords.technologyOf(text, kind.type()::equals).map(Found::technology).orElse(null), says);
		};
	}

	// a service: by the language its words name, else for want of anything else named
	private PartReading unnamed(DiagramBox box) {
		String text = box.text();
		String drawing = box.drawnAs().isEmpty() ? "" : "it is " + box.drawnAs() + ", and ";
		String why = DiagramWords.technology(text, SERVICE::equals)
			.map((language) -> "'" + text + "' names " + language.words() + ", a service's language")
			.orElse("nothing in '" + text + "' names another kind of part");
		return service(text, drawing + why);
	}

	// a part of ArchSim's export: its kind as drawn, its technology as its caption names
	// it
	private PartReading exported(DiagramBox box) {
		String why = "ArchSim's Mermaid export draws it so";
		if (box.family() == ComponentFamily.TRAFFIC) {
			return client(box.technology().isEmpty() ? box.label() : box.technology(), why);
		}
		String type = (box.family() != null) ? typeOf(box.family()) : SERVICE;
		return PartReading.part(type,
				DiagramWords.technologyOf(box.technology(), type::equals)
					.or(() -> DiagramWords.technologyOf(box.label(), type::equals))
					.map(Found::technology)
					.orElse(null),
				why);
	}

	// a client of the kind its words name, else clients
	private PartReading client(String text, String why) {
		return DiagramWords.technologyOf(text, (type) -> family(type) == ComponentFamily.TRAFFIC)
			.map((kind) -> PartReading.part(kind.type(), kind.technology(), why))
			.orElseGet(() -> PartReading.part(typeOf(ComponentFamily.TRAFFIC), null, why));
	}

	private static Optional<Found> roleAfter(String head, Found word) {
		return DiagramWords.roles(head).filter((role) -> role.start() >= word.end()).findFirst();
	}

	/**
	 * The words a box is called by: its label without what parentheses say it runs.
	 * @param box the box
	 * @return its label so
	 */
	private static String head(DiagramBox box) {
		return IN_PARENTHESES.matcher(box.label()).replaceAll(" ");
	}

	private static String typeOf(ComponentFamily family) {
		return TYPES.getOrDefault(family, SERVICE);
	}

	private static PartReading external(String text, String why) {
		return PartReading.part("external_api",
				DiagramWords.technologyOf(text, "external_api"::equals).map(Found::technology).orElse(null), why);
	}

	// a service, in the language its words name
	private static PartReading service(String text, String why) {
		return PartReading.part(SERVICE,
				DiagramWords.technology(text, SERVICE::equals).map(Found::technology).orElse(null), why);
	}

}
