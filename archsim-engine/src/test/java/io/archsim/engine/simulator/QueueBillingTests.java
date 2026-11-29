package io.archsim.engine.simulator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestInstance.Lifecycle;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.pricing.PriceSnapshots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.withinPercentage;

/**
 * A queue's consumers, and the parts they call, are billed for what the base load sends
 * them: the calls a message cost over the whole run, for each message the queue accepts
 * at the base load, not the rate they ran at while a backlog drained in the run's buckets
 * at the base load (ADR-0118). The Kafka template's burst, from 40 s to 55 s, leaves a
 * backlog that drains at the base load: its e-mail API, called once for each order its
 * consumers fulfil, is billed for the base load's orders, and an outage of its topic,
 * which loses orders, leaves that bill as it is, whether it falls in the burst or at the
 * base load. The notification template's burst leaves a backlog on each of its three
 * queues: its SMS provider is billed for the base load's messages. Each run is simulated
 * once, for every test.
 */
@TestInstance(Lifecycle.PER_CLASS)
class QueueBillingTests {

	private static final String EMAIL = "email";

	private static final String SMS = "sms";

	/** The base load's orders a second: 400 requests a second, a tenth of them writes. */
	private static final double BASE_ORDERS = 40;

	/**
	 * The base load's text messages a second: 12 requests a second, a quarter of them
	 * writes.
	 */
	private static final double BASE_TEXTS = 3;

	/** How near a bill is held to another, or to the base load's orders. */
	private static final double PERCENT = 5;

	private static final double SECONDS_PER_HOUR = 3600;

	private final Simulator simulator = new Simulator(StandardComponents.registry(), PriceSnapshots.shipped());

	private final JsonNode baseline = this.simulator.run(ReferenceDesigns.example("kafka-order-pipeline.json"),
			RunRequest.of(null));

	private final JsonNode outageInTheBurst = this.simulator.run(withTopicOutage(45), RunRequest.of(null));

	private final JsonNode outageAtTheBase = this.simulator.run(withTopicOutage(20), RunRequest.of(null));

	private final JsonNode notifications = this.simulator
		.run(ReferenceDesigns.example("notification-fanout-quotas.json"), RunRequest.of(null));

	@Test
	void run_aBacklogThatDrainsAtTheBaseLoad_billsTheEmailApiForTheBaseLoadsOrders() {
		assertThat(callsPerSecond(this.baseline, EMAIL)).isCloseTo(BASE_ORDERS, withinPercentage(PERCENT));
	}

	@Test
	void run_anOutageOfTheTopicInTheBurst_billsTheBaseLoadAsWithoutTheOutage() {
		assertThat(line(this.outageInTheBurst, EMAIL).required("monthly").doubleValue())
			.isCloseTo(line(this.baseline, EMAIL).required("monthly").doubleValue(), withinPercentage(PERCENT));
	}

	@Test
	void run_anOutageOfTheTopicAtTheBaseLoad_billsTheBaseLoadAsWithoutTheOutage() {
		assertThat(line(this.outageAtTheBase, EMAIL).required("monthly").doubleValue())
			.isCloseTo(line(this.baseline, EMAIL).required("monthly").doubleValue(), withinPercentage(PERCENT));
	}

	@Test
	void run_backlogsOnThreeQueues_billTheSmsProviderForTheBaseLoadsMessages() {
		assertThat(callsPerSecond(this.notifications, SMS)).isCloseTo(BASE_TEXTS, withinPercentage(PERCENT));
	}

	// the template with its orders topic down for 10 s from a moment of its run
	private static JsonNode withTopicOutage(double startS) {
		ObjectNode design = ReferenceDesigns.example("kafka-order-pipeline.json");
		((ArrayNode) design.at("/workload/faults")).addObject()
			.put("id", "topic-down")
			.put("kind", "outage")
			.put("target", "orders-topic")
			.put("startS", startS)
			.put("durationS", 10);
		return design;
	}

	// an API's calls a second at the base load, as its month bills them
	private static double callsPerSecond(JsonNode report, String api) {
		double month = report.at("/cost/hoursPerMonth").doubleValue() * SECONDS_PER_HOUR;
		return line(report, api).at("/items/0/quantity").doubleValue() / month;
	}

	// a part's line of a run's cost
	private static JsonNode line(JsonNode report, String id) {
		return report.at("/cost/byNode")
			.valueStream()
			.filter((line) -> line.path("id").stringValue("").equals(id))
			.findFirst()
			.orElseThrow(() -> new AssertionError("no cost line for " + id));
	}

}
