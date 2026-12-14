package io.archsim.engine.imports;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import tools.jackson.databind.JsonNode;

import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.pricing.PriceSnapshots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * A design from a Mermaid flowchart (ADR-0140): one part per box, one link per arrow, and
 * every guess in the report.
 */
class MermaidImportTests {

	private final DesignImporter importer = new DesignImporter(StandardComponents.registry(), PriceSnapshots.shipped());

	@Test
	void importDesign_arrowsBetweenBoxes_areLinksFromTailToHead() {
		ImportedDesign imported = imported("""
				flowchart LR
				  web[Web API] --> orders[Orders service]
				  orders --> db[(Orders DB)]
				""");

		assertThat(links(imported)).contains("web->orders", "orders->db");
	}

	@Test
	void importDesign_boxes_becomePartsLabelledByTheirText() {
		ImportedDesign imported = imported("""
				flowchart LR
				  web[Web API] --> orders[Orders service]
				  orders --> db[(Orders DB)]
				""");

		assertThat(parts(imported)).contains("web service Web API", "orders service Orders service",
				"db database Orders DB");
	}

	@Test
	void importDesign_noClientsDrawn_addsClientsSendingToTheEntryPoint() {
		ImportedDesign imported = imported("flowchart LR\n  web[Web API] --> orders[Orders service]\n");

		assertThat(links(imported)).contains("clients->web");
	}

	@Test
	void importDesign_usersDrawn_areTheClients() {
		ImportedDesign imported = imported("""
				graph TD
				  users((Users)) --> lb[Load balancer]
				  lb --> api[Catalog API]
				""");

		assertThat(parts(imported)).containsExactly("users traffic_source Users", "lb load_balancer Load balancer",
				"api service Catalog API");
	}

	@Test
	void importDesign_labelNamingATechnology_isThatTechnologysPart() {
		ImportedDesign imported = imported("flowchart LR\n  api[API] --> sessions[Session cache<br/>Redis]\n");

		assertThat(imported.report().guessed())
			.contains("sessions: Cache (redis), because 'Session cache Redis' names Redis");
	}

	@Test
	void importDesign_labelNamingATechnologyBesideARole_isAServiceUsingIt() {
		ImportedDesign imported = imported("flowchart LR\n  q[[Orders topic]] --> c[Order consumer - Kafka]\n");

		assertThat(parts(imported)).contains("c service Order consumer - Kafka");
	}

	@Test
	void importDesign_cylinder_isADatabase() {
		ImportedDesign imported = imported("flowchart LR\n  api[API] --> store[(Store)]\n");

		assertThat(imported.report().guessed()).contains("store: Database, because it is drawn as a cylinder");
	}

	@Test
	void importDesign_queueToItsConsumer_isALink() {
		ImportedDesign imported = imported("flowchart LR\n  api[API] --> q[Orders queue] --> worker[Fulfilment]\n");

		assertThat(links(imported)).contains("api->q", "q->worker");
	}

	@Test
	void importDesign_lineWithoutArrowhead_isSuggestedNotLinked() {
		ImportedDesign imported = imported("flowchart LR\n  api[API] --- billing[Billing]\n");

		assertThat(links(imported)).doesNotContain("api->billing", "billing->api");
		assertThat(imported.report().suggestions()).extracting((link) -> link.path("target").stringValue())
			.contains("billing");
	}

	@Test
	void importDesign_arrowOutOfADatabase_suggestsTheCallTheOtherWay() {
		ImportedDesign imported = imported("flowchart LR\n  db[(Orders DB)] --> api[API]\n");

		assertThat(links(imported)).doesNotContain("db->api");
		assertThat(imported.report().suggestions())
			.extracting((link) -> link.path("source").stringValue() + "->" + link.path("target").stringValue())
			.containsExactly("api->db");
	}

	@Test
	void importDesign_monitoringBox_isLeftOut() {
		ImportedDesign imported = imported("flowchart LR\n  api[API] --> prom[Prometheus]\n");

		assertThat(parts(imported)).noneMatch((part) -> part.startsWith("prom "));
		assertThat(imported.report().ignored()).contains("prom: 'Prometheus' is monitoring, not on the request path");
	}

	@Test
	void importDesign_subgraph_isAGroupNotAPart() {
		ImportedDesign imported = imported("""
				flowchart LR
				  subgraph vpc [Production VPC]
				    api[API] --> db[(DB)]
				  end
				""");

		assertThat(parts(imported)).noneMatch((part) -> part.startsWith("vpc "));
		assertThat(imported.report().ignored()).contains("subgraph 'Production VPC': a group, not a part");
	}

	@Test
	void importDesign_chainsAndAmpersands_linkEveryPair() {
		ImportedDesign imported = imported("flowchart LR\n  a[A] & b[B] --> c[C] --> d[D]\n");

		assertThat(links(imported)).contains("a->c", "b->c", "c->d");
	}

	@Test
	void importDesign_markdownWithAMermaidBlock_readsTheBlock() {
		ImportedDesign imported = imported("""
				# RFC 42: orders

				```mermaid
				flowchart LR
				  api[API] --> db[(DB)]
				```
				""");

		assertThat(links(imported)).contains("api->db");
	}

	@Test
	void importDesign_frontMatterTitle_namesTheDesign() {
		ImportedDesign imported = imported("---\ntitle: Orders RFC\n---\nflowchart LR\n  api[API] --> db[(DB)]\n");

		assertThat(imported.document().at("/metadata/name").stringValue()).isEqualTo("Orders RFC");
	}

	@Test
	void importDesign_sequenceDiagram_isRefusedNamingWhatIsRead() {
		assertThatExceptionOfType(ImportRefusedException.class)
			.isThrownBy(() -> imported("sequenceDiagram\n  a->>b: hi\n"))
			.withMessage("not a Mermaid flowchart: a sequenceDiagram (ArchSim reads flowchart and graph diagrams)");
	}

	@Test
	void importDesign_flowchartWithNoBoxes_isRefused() {
		assertThatExceptionOfType(ImportRefusedException.class).isThrownBy(() -> imported("flowchart LR\n"))
			.withMessage("a Mermaid flowchart with no boxes");
	}

	@Test
	void importDesign_flowchartElk_isAFlowchart() {
		ImportedDesign imported = imported("flowchart-elk LR\n  api[API] --> db[(DB)]\n");

		assertThat(links(imported)).contains("api->db");
	}

	@Test
	void importDesign_numbersOfAHandDrawnDiagram_areNotSet() {
		ImportedDesign imported = imported("flowchart LR\n  api[API] --> db[(DB)]\n");

		assertThat(imported.document().path("provenance").isEmpty()).isTrue();
	}

	@Test
	void importDesign_archSimsExport_isMappedWithTheSizesItStates() {
		ImportedDesign imported = imported("""
				%% Generated by ArchSim from "Shop". Review before publishing.
				flowchart LR
				  api[["Orders API · Java · ×3"]]
				  db[("Orders DB · PostgreSQL · +2 replicas")]
				  api -->|"reads 300ms"| db
				""");

		assertThat(imported.report().mapped()).contains(
				"api: Service / API Servers (java), from ArchSim's Mermaid export; replicas 3",
				"db: Database (postgresql), from ArchSim's Mermaid export; readReplicas 2");
		assertThat(imported.document().at("/metadata/name").stringValue()).isEqualTo("Shop");
	}

	@Test
	void importDesign_archSimsExportOfALinkCarryingBoth_guessesNothingOfIt() {
		ImportedDesign imported = imported("""
				%% Generated by ArchSim from "Shop". Review before publishing.
				flowchart LR
				  api[["Orders API · ×1"]]
				  db[("Orders DB")]
				  api --> db
				""");

		assertThat(imported.report().guessed()).noneMatch((line) -> line.startsWith("links carry"));
	}

	@Test
	void importDesign_handDrawnLabelWithATimeout_setsNoNumber() {
		ImportedDesign imported = imported("flowchart LR\n  api[API] -->|reads 250ms| db[(DB)]\n");

		assertThat(imported.document().at("/architecture/edges/0/config/timeoutMs").isNull()).isTrue();
		assertThat(imported.document().path("provenance").isEmpty()).isTrue();
	}

	@Test
	void importDesign_exportedLabelWithATimeout_setsItAssumedAndSaysSo() {
		ImportedDesign imported = imported("""
				%% Generated by ArchSim from "Shop". Review before publishing.
				flowchart LR
				  api[["API · ×2"]]
				  db[("DB")]
				  api -->|"reads 250ms"| db
				""");

		assertThat(imported.document().at("/architecture/edges/0/config/timeoutMs").asInt()).isEqualTo(250);
		assertThat(imported.document().at("/provenance/edges~1api-db~1timeoutMs/source").stringValue())
			.isEqualTo("imported from Mermaid");
		assertThat(imported.report().mapped()).contains("arrow api -> db: timeoutMs 250");
	}

	@Test
	@Timeout(10)
	void importDesign_ampersandsOnBothSidesOfALink_linksEachPairOnce() {
		ImportedDesign imported = imported(
				"flowchart LR\n  " + "a & ".repeat(2000) + "a --> " + "b & ".repeat(2000) + "b\n");

		assertThat(links(imported)).containsOnlyOnce("a->b");
	}

	@Test
	@Timeout(10)
	void importDesign_moreBoxesThanADesignHolds_isRefused() {
		StringBuilder chart = new StringBuilder("flowchart LR\n");
		for (int box = 0; box < 20_000; box++) {
			chart.append("  n").append(box).append('\n');
		}

		assertThatExceptionOfType(ImportRefusedException.class).isThrownBy(() -> imported(chart.toString()))
			.withMessage("a Mermaid flowchart with more than 200 boxes, the most parts a design holds");
	}

	@Test
	@Timeout(10)
	void importDesign_moreArrowsThanADesignHolds_isRefusedBeforeTheyAreDrawn() {
		StringBuilder sources = new StringBuilder();
		StringBuilder targets = new StringBuilder();
		for (int box = 0; box < 100; box++) {
			sources.append(" & s").append(box);
			targets.append(" & t").append(box);
		}

		assertThatExceptionOfType(ImportRefusedException.class)
			.isThrownBy(() -> imported("flowchart LR\n  s" + sources + " --> t" + targets + "\n"))
			.withMessage("a Mermaid flowchart with more than 1000 arrows, the most links a design holds");
	}

	@Test
	void importDesign_exportedCacheWithoutAMissArrow_getsNoLink() {
		ImportedDesign imported = imported("""
				%% Generated by ArchSim from "Board". Review before publishing.
				flowchart LR
				  agg[["Aggregator · ×1"]]
				  board(["Leaderboard · Redis"])
				  history[("History")]
				  agg -->|"writes"| board
				  agg -->|"writes"| history
				""");

		assertThat(links(imported)).contains("agg->board", "agg->history").doesNotContain("board->history");
	}

	@Test
	void importDesign_arrowIntoClients_isLeftOut() {
		ImportedDesign imported = imported("flowchart LR\n  users((Users)) --> api[API]\n  api --> users\n");

		assertThat(imported.report().ignored()).contains("arrow api -> users: clients only send requests");
	}

	@Test
	void importDesign_arrowToAGroup_isLeftOut() {
		ImportedDesign imported = imported("""
				flowchart LR
				  subgraph billing [Billing]
				    invoices[Invoices]
				  end
				  api[API] --> billing
				""");

		assertThat(imported.report().ignored()).contains("arrow api -> billing: billing is a group, not a part");
	}

	@Test
	void importDesign_statementItCannotRead_isListedAsIgnored() {
		ImportedDesign imported = imported("flowchart LR\n  api[API] --> db[(DB)]\n  api --> \n");

		assertThat(imported.report().ignored()).contains("'api -->': not read");
	}

	@Test
	void importDesign_function_isAServerlessServiceListedAsAGuess() {
		ImportedDesign imported = imported("flowchart LR\n  api[Resize function] --> s3[(Images on S3)]\n");

		assertThat(imported.report().guessed()).contains("api: serverless, because 'Resize function' says function");
		assertThat(imported.document().at("/architecture/nodes/0/config/platform").stringValue())
			.isEqualTo("serverless");
	}

	@Test
	void importDesign_arrowOutOfACacheToAService_suggestsTheCallTheOtherWay() {
		ImportedDesign imported = imported("flowchart LR\n  c[Redis] --> api[API]\n");

		assertThat(imported.report().suggestions())
			.extracting((link) -> link.path("source").stringValue() + "->" + link.path("target").stringValue())
			.containsExactly("api->c");
	}

	@Test
	void importDesign_cdnInFrontOfAGateway_readsFromItOnAMissAndValidates() {
		ImportedDesign imported = imported("""
				flowchart LR
				  users((Users)) --> cdn[CloudFront] --> gw[API Gateway]
				  gw --> api[API]
				""");

		assertThat(imported.document().at("/architecture/edges/1/sourcePort").stringValue()).isEqualTo("miss");
		assertThat(imported.document().at("/architecture/edges/1/config/requestTypes").toString())
			.isEqualTo("[\"read\"]");
		assertThat(imported.report().issues()).isEmpty();
	}

	private ImportedDesign imported(String text) {
		return this.importer.importDesign(ImportFormat.MERMAID, text, null);
	}

	/**
	 * The parts of a design.
	 * @param imported the design
	 * @return each part's id, type and label, separated by spaces
	 */
	static List<String> parts(ImportedDesign imported) {
		return imported.document()
			.at("/architecture/nodes")
			.valueStream()
			.map((node) -> node.path("id").stringValue() + " " + node.path("type").stringValue() + " "
					+ node.path("label").stringValue())
			.toList();
	}

	/**
	 * The links of a design.
	 * @param imported the design
	 * @return each link as {@code source->target}
	 */
	static List<String> links(ImportedDesign imported) {
		return imported.document().at("/architecture/edges").valueStream().map(MermaidImportTests::link).toList();
	}

	private static String link(JsonNode edge) {
		return edge.path("source").stringValue() + "->" + edge.path("target").stringValue();
	}

}
