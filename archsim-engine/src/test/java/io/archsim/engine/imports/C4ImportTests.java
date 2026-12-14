package io.archsim.engine.imports;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.pricing.PriceSnapshots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * A design from a C4 model diagram (ADR-0140), in C4-PlantUML's macros or a Mermaid C4
 * diagram: a part per element on the request path, a link per relation.
 */
class C4ImportTests {

	private static final String CONTAINERS = """
			@startuml
			!include <C4/C4_Container>
			title Internet banking
			Person(customer, "Customer", "A customer of the bank")
			System_Boundary(bank, "Internet banking") {
			  Container(spa, "Single-Page App", "JavaScript and Angular", "The banking UI")
			  Container(api, "API Application", "Java and Spring MVC", "The banking API")
			  ContainerDb(db, "Database", "Oracle Database Schema", "Accounts and logins")
			}
			System_Ext(mail, "E-mail system", "Microsoft Exchange")
			Rel(customer, spa, "Uses", "HTTPS")
			Rel(spa, api, "Calls", "JSON/HTTPS")
			Rel_Back(db, api, "Reads from and writes to", "JDBC")
			Rel(api, mail, "Sends e-mail using", "SMTP")
			SHOW_LEGEND()
			@enduml
			""";

	private final DesignImporter importer = new DesignImporter(StandardComponents.registry(), PriceSnapshots.shipped());

	@Test
	void importDesign_containerDiagram_isAPartPerElementOnTheRequestPath() {
		ImportedDesign imported = imported(CONTAINERS);

		assertThat(ImportedDesigns.parts(imported)).containsExactly("spa web_client Single-Page App",
				"api service API Application", "db database Database", "mail external_api E-mail system");
	}

	@Test
	void importDesign_containerTechnology_namesThePartsTechnology() {
		ImportedDesign imported = imported(CONTAINERS);

		assertThat(imported.report().guessed()).contains(
				"api: Service / API Servers (java), because it is a C4 Container, and 'API Application Java and "
						+ "Spring MVC' names Java, a service's language",
				"db: Database (oracle), because it is a C4 ContainerDb and 'Database Oracle Database Schema' names "
						+ "Oracle Database");
	}

	@Test
	void importDesign_relations_areLinksAndRelBackIsDrawnFromItsSecondElement() {
		ImportedDesign imported = imported(CONTAINERS);

		assertThat(ImportedDesigns.links(imported)).containsExactly("spa->api", "api->db", "api->mail");
	}

	@Test
	void importDesign_personWhoUsesAClientApp_isLeftOutForTheApp() {
		ImportedDesign imported = imported(CONTAINERS);

		assertThat(imported.report().ignored()).contains("customer: 'Customer' sends to no part");
	}

	@Test
	void importDesign_boundary_isAGroupNotAPart() {
		ImportedDesign imported = imported(CONTAINERS);

		assertThat(imported.report().ignored()).contains("boundary 'Internet banking': a group, not a part");
	}

	@Test
	void importDesign_title_namesTheDesign() {
		ImportedDesign imported = imported(CONTAINERS);

		assertThat(imported.document().at("/metadata/name").stringValue()).isEqualTo("Internet banking");
	}

	@Test
	void importDesign_personCallingASystem_isTheClients() {
		ImportedDesign imported = imported("""
				Person(user, "Shopper")
				System(shop, "Shop")
				SystemDb(orders, "Orders", "PostgreSQL")
				Rel(user, shop, "Buys from")
				Rel(shop, orders, "Stores orders in")
				""");

		assertThat(ImportedDesigns.parts(imported)).containsExactly("user traffic_source Shopper", "shop service Shop",
				"orders database Orders");
	}

	@Test
	void importDesign_queueAndNamedTechnology_areReadFromTheMacro() {
		ImportedDesign imported = imported("""
				Container(api, "Orders API", $techn="Go")
				ContainerQueue(events, "Order events", "Kafka")
				Container(worker, "Fulfilment", "Go")
				Rel(api, events, "Publishes")
				Rel(events, worker, "Delivers")
				""");

		assertThat(ImportedDesigns.parts(imported)).contains("events message_queue Order events");
		assertThat(ImportedDesigns.links(imported)).contains("api->events", "events->worker");
	}

	@Test
	void importDesign_twoWayRelation_isSuggestedNotLinked() {
		ImportedDesign imported = imported("""
				Container(a, "Orders")
				Container(b, "Billing")
				BiRel(a, b, "Syncs")
				""");

		assertThat(ImportedDesigns.links(imported)).doesNotContain("a->b", "b->a");
		assertThat(imported.report().suggestions()).hasSize(1);
	}

	@Test
	void importDesign_mermaidC4Diagram_isReadAsC4() {
		ImportedDesign imported = this.importer.importDesign(ImportFormat.MERMAID, """
				C4Container
				title Shop
				Person(user, "Shopper")
				Container(api, "Shop API", "Node.js")
				ContainerDb(db, "Orders", "MongoDB")
				Rel(user, api, "Uses")
				Rel(api, db, "Reads and writes")
				UpdateRelStyle(user, api, $offsetY="-40")
				""", null);

		assertThat(ImportedDesigns.parts(imported)).containsExactly("user traffic_source Shopper",
				"api service Shop API", "db database Orders");
		assertThat(imported.report().source()).isEqualTo("C4");
	}

	@Test
	void importDesign_markdownWithAPlantUmlBlock_readsTheBlock() {
		ImportedDesign imported = imported("# RFC\n\n```plantuml\n" + CONTAINERS + "```\n");

		assertThat(ImportedDesigns.links(imported)).contains("spa->api");
	}

	@Test
	void importDesign_textWithNoElement_isRefused() {
		assertThatExceptionOfType(ImportRefusedException.class).isThrownBy(() -> imported("flowchart LR\n  a --> b\n"))
			.withMessage("not a C4 diagram: it has no Person, System, Container or Component");
	}

	@Test
	void importDesign_macroItCannotRead_isListedAsIgnored() {
		ImportedDesign imported = imported("Container(a, \"API\")\nFrobnicate(a)\n");

		assertThat(imported.report().ignored()).contains("'Frobnicate(a)': not read");
	}

	@Test
	void importDesign_quotedCommasAndNamedArguments_areOneArgumentEach() {
		ImportedDesign imported = imported("""
				Container(api, "Orders, Payments API", $descr="Takes orders, payments", $techn="Go")
				ContainerDb(db, "Orders", "PostgreSQL, 16")
				Rel(api, db, "Reads, writes")
				""");

		assertThat(ImportedDesigns.parts(imported)).contains("api service Orders, Payments API", "db database Orders");
		assertThat(imported.report().guessed()).anyMatch((line) -> line.startsWith("api: Service / API Servers (go)"));
	}

	@Test
	void importDesign_plantUmlComments_areLeftOut() {
		ImportedDesign imported = imported("""
				' Container(old, "Old API")
				/' Container(older, "Older API")
				   Container(oldest, "Oldest API") '/
				Container(api, "API")
				""");

		assertThat(ImportedDesigns.parts(imported)).noneMatch((part) -> part.startsWith("old"));
	}

	@Test
	void importDesign_numberedRelationOfADynamicDiagram_isALink() {
		ImportedDesign imported = imported("""
				Container(api, "API")
				ContainerDb(db, "DB")
				RelIndex(1, api, db, "Reads")
				""");

		assertThat(ImportedDesigns.links(imported)).contains("api->db");
	}

	@Test
	void importDesign_deploymentNode_isAGroup() {
		ImportedDesign imported = imported("""
				Deployment_Node(aws, "AWS eu-west-1", "Amazon Web Services") {
				  Container(api, "API", "Java")
				}
				""");

		assertThat(imported.report().ignored()).contains("boundary 'AWS eu-west-1': a group, not a part");
	}

	@Test
	void importDesign_externalPerson_isClients() {
		ImportedDesign imported = imported("""
				Person_Ext(partner, "Partner")
				System(shop, "Shop")
				Rel(partner, shop, "Calls")
				""");

		assertThat(ImportedDesigns.parts(imported)).contains("partner api_consumer Partner");
	}

	@Test
	@Timeout(10)
	void importDesign_moreElementsThanADesignHolds_isRefused() {
		StringBuilder diagram = new StringBuilder();
		for (int element = 0; element < 20_000; element++) {
			diagram.append("Container(c").append(element).append(", \"C\")\n");
		}

		assertThatExceptionOfType(ImportRefusedException.class).isThrownBy(() -> imported(diagram.toString()))
			.withMessage("a C4 diagram with more than 200 boxes, the most parts a design holds");
	}

	@Test
	@Timeout(10)
	void importDesign_aLineOfSpacesAfterAMacro_isReadInLinearTime() {
		ImportedDesign imported = imported("Person(u, \"U\")\nPerson(a)" + " ".repeat(250_000) + "x\n");

		assertThat(imported.report().ignored()).contains("'Person(a)" + " ".repeat(71) + "…': not read");
	}

	@Test
	void importDesign_aLongLineOfEmojiItCannotRead_isCutBetweenCharacters() {
		ImportedDesign imported = imported("Container(api, \"API\")\n" + "😀".repeat(100) + "\n");

		assertThat(imported.report().ignored()).contains("'" + "😀".repeat(80) + "…': not read");
	}

	@Test
	void importDesign_mermaidC4DiagramWithNoElement_isRefused() {
		assertThatExceptionOfType(ImportRefusedException.class)
			.isThrownBy(() -> this.importer.importDesign(ImportFormat.MERMAID, "C4Context\n  title Shop\n", null))
			.withMessage("not a C4 diagram: it has no Person, System, Container or Component");
	}

	@Test
	void importDesign_mermaidC4FrontMatterTitle_namesTheDesign() {
		ImportedDesign imported = this.importer.importDesign(ImportFormat.MERMAID, """
				---
				title: Front
				---
				C4Container
				Container(api, "API")
				""", null);

		assertThat(imported.document().at("/metadata/name").stringValue()).isEqualTo("Front");
	}

	@Test
	void importDesign_relationToNoElement_isListedAsIgnored() {
		ImportedDesign imported = imported("Container(api, \"API\")\nRel(api, nowhere, \"Calls\")\n");

		assertThat(imported.report().ignored()).contains("relation api -> nowhere: nowhere is not an element");
	}

	@Test
	void importDesign_relationToABoundary_isListedAsIgnored() {
		ImportedDesign imported = imported("""
				Person(u, "User")
				System_Boundary(b, "Bank") {
				  Container(api, "API")
				}
				Rel(u, b, "Uses")
				""");

		assertThat(imported.report().ignored()).contains("relation u -> b: b is a group, not a part");
	}

	@Test
	void importDesign_aMacroNamedLikeAStylingOne_isListedAsNotRead() {
		ImportedDesign imported = imported("Container(api, \"API\")\nAddress(api)\n");

		assertThat(imported.report().ignored()).contains("'Address(api)': not read");
	}

	private ImportedDesign imported(String text) {
		return this.importer.importDesign(ImportFormat.C4, text, null);
	}

}
