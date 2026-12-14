package io.archsim.engine.imports;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import io.archsim.engine.export.DesignExporter;
import io.archsim.engine.export.ExportFormat;
import io.archsim.engine.load.ComponentFamily;
import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.pricing.PriceSnapshots;
import io.archsim.parity.Repository;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ArchSim's Mermaid export of each template, imported back (ADR-0140): the same parts, by
 * label, of the same kinds, with the technologies and sizes the export states, and the
 * same links, from the same ports, carrying the same request types, with the same
 * timeouts. Kubernetes clusters are left out, as the export draws none. The export draws
 * every kind of client alike, a technology the template leaves generic not at all, no
 * cache's shards and no link setting (a cache-aside link's {@code readsOnMiss}, which the
 * import guesses and lists), and no workload: a design whose clients only read or only
 * write has the errors of the default workload, which sends both.
 */
class MermaidRoundTripTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final DesignExporter exporter = new DesignExporter(StandardComponents.registry(), PriceSnapshots.shipped());

	private final DesignImporter importer = new DesignImporter(StandardComponents.registry(), PriceSnapshots.shipped());

	@TestFactory
	Stream<DynamicTest> importDesign_mermaidExportOfATemplate_hasItsPartsAndLinks() throws IOException {
		try (Stream<Path> files = Files.list(Repository.examples())) {
			return files.filter((file) -> file.toString().endsWith(".json"))
				.sorted()
				.toList()
				.stream()
				.map((file) -> DynamicTest.dynamicTest(file.getFileName().toString(), () -> roundTrip(file)));
		}
	}

	private void roundTrip(Path file) {
		JsonNode template = read(file);
		String mermaid = this.exporter.export(template, ExportFormat.MERMAID);

		ImportedDesign imported = this.importer.importDesign(ImportFormat.MERMAID, mermaid, null);

		Set<String> generic = genericLabels(template);
		assertThat(parts(imported.document(), generic)).containsExactlyInAnyOrderElementsOf(parts(template, generic));
		assertThat(links(imported.document())).containsExactlyInAnyOrderElementsOf(links(template));
		assertThat(imported.report().issues())
			.filteredOn((issue) -> "error".equals(issue.path("severity").stringValue()))
			.extracting((issue) -> issue.path("code").stringValue())
			.allMatch("source.unrouted_types"::equals);
	}

	// the labels of the parts whose technology the template leaves generic, which the
	// export does not state
	private static Set<String> genericLabels(JsonNode template) {
		return template.at("/architecture/nodes")
			.valueStream()
			.filter((node) -> "generic".equals(node.at("/config/technology").asString("generic")))
			.map((node) -> node.path("label").stringValue())
			.collect(Collectors.toSet());
	}

	// each part the export draws, as it states it: its label, its kind, its technology
	// unless generic, and the sizes its caption shows
	private static List<String> parts(JsonNode document, Set<String> generic) {
		return document.at("/architecture/nodes")
			.valueStream()
			.filter((node) -> !"kubernetes_cluster".equals(node.path("type").stringValue()))
			.map((node) -> part(node, generic.contains(node.path("label").stringValue())))
			.toList();
	}

	private static String part(JsonNode node, boolean generic) {
		JsonNode config = node.path("config");
		String type = node.path("type").stringValue();
		ComponentFamily family = ComponentFamily.of(type, StandardComponents.registry());
		String technology = config.path("technology").asString("generic");
		StringBuilder part = new StringBuilder(node.path("label").stringValue()).append(" ")
			.append(family)
			.append((generic || "generic".equals(technology)) ? "" : " " + technology);
		sizes(family, config).forEach((size) -> part.append(" ").append(size));
		return part.toString();
	}

	// the sizes the export's caption shows that differ from their defaults
	private static List<String> sizes(ComponentFamily family, JsonNode config) {
		if ("serverless".equals(config.path("platform").asString(""))) {
			return List.of("serverless");
		}
		if (config.path("autoscaling").asBoolean(false)) {
			return List.of("from " + config.path("minReplicas").asInt(), "to " + config.path("maxReplicas").asInt());
		}
		return switch (family) {
			case COMPUTE -> List.of("x" + config.path("replicas").asInt(1));
			case DATABASE -> List.of("shards " + config.path("shards").asInt(1),
					"read replicas " + config.path("readReplicas").asInt(0));
			default -> List.of();
		};
	}

	// each link as the labels of the parts it joins, its port, its request types and its
	// timeout
	private static List<String> links(JsonNode document) {
		JsonNode nodes = document.at("/architecture/nodes");
		return document.at("/architecture/edges").valueStream().map((edge) -> link(nodes, edge)).toList();
	}

	private static String link(JsonNode nodes, JsonNode edge) {
		JsonNode timeout = edge.at("/config/timeoutMs");
		return label(nodes, edge.path("source").stringValue()) + " -" + edge.path("sourcePort").asString("out") + "-> "
				+ label(nodes, edge.path("target").stringValue()) + " " + edge.at("/config/requestTypes") + " timeout "
				+ (timeout.isNumber() ? String.valueOf(timeout.asDouble()) : "none");
	}

	private static String label(JsonNode nodes, String id) {
		return nodes.valueStream()
			.filter((node) -> node.path("id").stringValue().equals(id))
			.map((node) -> node.path("label").stringValue())
			.findFirst()
			.orElse(id);
	}

	private static JsonNode read(Path file) {
		try {
			return JSON.readTree(Files.readString(file));
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
