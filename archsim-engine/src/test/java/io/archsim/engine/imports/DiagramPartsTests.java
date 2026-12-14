package io.archsim.engine.imports;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.archsim.engine.load.ComponentFamily;
import io.archsim.model.component.standard.StandardComponents;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a box of a diagram is taken for (ADR-0140).
 */
class DiagramPartsTests {

	private final DiagramParts parts = new DiagramParts(StandardComponents.registry());

	@Test
	void read_labelNamingATechnology_isItsPart() {
		PartReading reading = read("Orders DB (PostgreSQL)");

		assertThat(reading)
			.isEqualTo(PartReading.part("database", "postgresql", "'Orders DB (PostgreSQL)' names PostgreSQL"));
	}

	@Test
	void read_technologyBesideARole_isAServiceInItsLanguage() {
		PartReading reading = read("Kafka consumer (Java)");

		assertThat(reading.type()).isEqualTo("service");
		assertThat(reading.technology()).isEqualTo("java");
	}

	@Test
	void read_aVendorBesideARole_isStillTheThirdParty() {
		PartReading reading = read("Stripe API");

		assertThat(reading.type()).isEqualTo("external_api");
		assertThat(reading.technology()).isEqualTo("payments");
	}

	@Test
	void read_aKindBesideARole_isAService() {
		PartReading reading = read("Cache warmer service");

		assertThat(reading.type()).isEqualTo("service");
	}

	@Test
	void read_aQueueWord_isAQueue() {
		PartReading reading = read("Order events topic");

		assertThat(reading).isEqualTo(PartReading.part("message_queue", null, "'Order events topic' says topic"));
	}

	@Test
	void read_aFunction_isAServerlessService() {
		PartReading reading = read("Thumbnail function");

		assertThat(reading.type()).isEqualTo("service");
		assertThat(reading.serverless()).isEqualTo("function");
	}

	@Test
	void read_users_areClients() {
		PartReading reading = read("Mobile users");

		assertThat(reading.type()).isEqualTo("mobile_app");
	}

	@Test
	void read_monitoring_isLeftOut() {
		PartReading reading = read("Grafana dashboards");

		assertThat(reading.type()).isNull();
		assertThat(reading.why()).isEqualTo("'Grafana dashboards' is monitoring, not on the request path");
	}

	@Test
	void read_nothingNamed_isAService() {
		PartReading reading = read("Billing");

		assertThat(reading)
			.isEqualTo(PartReading.part("service", null, "nothing in 'Billing' names another kind of part"));
	}

	@Test
	void read_drawnAsADatabaseNamingACache_isTheCache() {
		DiagramBox box = DiagramBox.plain("s", "Sessions", "Redis")
			.drawnAs(ComponentFamily.DATABASE, "a C4 ContainerDb");

		PartReading reading = this.parts.read(box);

		assertThat(reading.type()).isEqualTo("cache");
	}

	@Test
	void read_drawnAsADatabaseNamingADatabaseAndACache_isTheDatabase() {
		DiagramBox box = DiagramBox.plain("s", "Redis sessions in PostgreSQL", "")
			.drawnAs(ComponentFamily.DATABASE, "drawn as a cylinder");

		PartReading reading = this.parts.read(box);

		assertThat(reading.technology()).isEqualTo("postgresql");
	}

	@Test
	void read_drawnAsADatabaseNamingLogs_isTheDatabase() {
		DiagramBox box = DiagramBox.plain("l", "Order logs DB", "").drawnAs(ComponentFamily.DATABASE, "a cylinder");

		PartReading reading = this.parts.read(box);

		assertThat(reading.type()).isEqualTo("database");
	}

	@ParameterizedTest
	@CsvSource({ "Logging API, service", "Event logs (Cassandra), database", "Reverse proxy (Rust), load_balancer",
			"Cache (Java), cache", "Users DB (Java app), database", "Gateway (Go), load_balancer",
			"Spring Cloud Gateway, load_balancer", "Mobile app backend, service", "Mobile app API, service",
			"Admin users, traffic_source", "Users service, service", "Job queue, message_queue",
			"Queue worker, service", "Price Oracle, service", "Oracle DB, database", "Email gateway, external_api",
			"Redis queue, message_queue", "DynamoDB Streams, message_queue", "Search index, database",
			"Session store, database", "Warehouse, service", "LLM service, service", "GPT wrapper service, service",
			"Guard rails service, service", "Order logs DB, database", "Object store, external_api",
			"Cache warmer, service" })
	void read_label_isItsKindOfPart(String label, String type) {
		PartReading reading = read(label);

		assertThat(reading.type()).as(reading.why()).isEqualTo(type);
	}

	@Test
	void read_aLanguageAlone_isAServiceInIt() {
		PartReading reading = read("Checkout (Java)");

		assertThat(reading)
			.isEqualTo(PartReading.part("service", "java", "'Checkout (Java)' names Java, a service's language"));
	}

	@Test
	void read_lowerCaseGo_namesNoLanguage() {
		PartReading reading = read("Pay-as-you-go billing");

		assertThat(reading.technology()).isNull();
	}

	@Test
	void read_aLanguageInALoadBalancersText_namesNoType() {
		DiagramBox box = DiagramBox.plain("lb", "Load balancer", "Go");

		PartReading reading = this.parts.read(box);

		assertThat(reading.type()).isEqualTo("load_balancer");
	}

	@Test
	void read_externalNamingNothing_isAThirdParty() {
		DiagramBox box = new DiagramBox("x", "Tax rates", "", null, true, "a C4 System_Ext", null);

		PartReading reading = this.parts.read(box);

		assertThat(reading)
			.isEqualTo(PartReading.part("external_api", null, "it is a C4 System_Ext, outside the design"));
	}

	@Test
	void read_aPersonNamingNothing_isClients() {
		DiagramBox box = DiagramBox.plain("u", "Customer", "").drawnAs(ComponentFamily.TRAFFIC, "a C4 Person");

		PartReading reading = this.parts.read(box);

		assertThat(reading).isEqualTo(PartReading.part("traffic_source", null, "it is a C4 Person"));
	}

	private PartReading read(String label) {
		return this.parts.read(DiagramBox.plain("box", label, ""));
	}

}
