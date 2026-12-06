package io.archsim.engine.simulator;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.pricing.PriceSnapshots;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A message whose consumer outlives its visibility timeout reappears as one message, and
 * the delivery that ran out counts among its deliveries (ADR-0135): it is delivered its
 * queue's deliveries in all, then dead-lettered, whether its deliveries fail or succeed
 * after their timeout, as SQS moves a message past its receive count to the dead-letter
 * queue.
 */
class RedeliveryTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** The deliveries a message gets before it is dead-lettered. */
	private static final int MAX_DELIVERIES = 3;

	private final Simulator simulator = new Simulator(StandardComponents.registry(), PriceSnapshots.shipped());

	@Test
	void run_aConsumerThatOutlivesItsTimeoutAndFails_deliversEachMessageExactlyItsDeliveries() {
		JsonNode report = this.simulator.run(consumerCallingASlowApi(1.0), RunRequest.of(null));

		assertDeliveredItsDeliveries(report);
	}

	@Test
	void run_aConsumerThatOutlivesItsTimeoutAndFails_losesEveryMeasuredMessage() {
		JsonNode summary = this.simulator.run(consumerCallingASlowApi(1.0), RunRequest.of(null)).required("summary");

		assertThat(summary.required("lostMessages").longValue()).isEqualTo(summary.required("arrived").longValue());
	}

	@Test
	void run_aConsumerThatOutlivesItsTimeoutAndSucceeds_processesEachMessageItsDeliveries() {
		JsonNode report = this.simulator.run(consumerCallingASlowApi(0.0), RunRequest.of(null));

		assertDeliveredItsDeliveries(report);
	}

	@Test
	void run_aConsumerThatOutlivesItsTimeoutAndSucceeds_deadLettersEveryMeasuredMessage() {
		JsonNode summary = this.simulator.run(consumerCallingASlowApi(0.0), RunRequest.of(null)).required("summary");

		assertThat(summary.required("lostMessages").longValue()).isEqualTo(summary.required("arrived").longValue());
	}

	private static void assertDeliveredItsDeliveries(JsonNode report) {
		long published = ReferenceDesigns.nodeOf(report, "queue").at("/accounting/arrivals").longValue();
		long delivered = ReferenceDesigns.nodeOf(report, "api").at("/accounting/arrivals").longValue();
		assertThat(published).isPositive();
		assertThat(delivered).isEqualTo(published * MAX_DELIVERIES);
	}

	// an SQS queue whose consumer calls an API that answers after 2 s: twice its timeout
	private static JsonNode consumerCallingASlowApi(double errorRate) {
		return JSON.readTree("""
				{"schemaVersion": "1.12", "kind": "archsim.architecture", "metadata": {"name": "case"},
				 "architecture": {"autoSize": false,
				   "nodes": [{"id": "clients", "type": "traffic_source", "config": {}},
				             {"id": "queue", "type": "message_queue",
				              "config": {"technology": "sqs", "consumers": 50, "visibilityTimeoutS": 1,
				                         "maxDeliveries": %d, "consumerTimeMs": {"kind": "constant", "value": 1}}},
				             {"id": "api", "type": "external_api",
				              "config": {"latencyMs": {"kind": "constant", "value": 2000}, "errorRate": %s}}],
				   "edges": [{"id": "clients-queue", "source": "clients", "target": "queue"},
				             {"id": "queue-api", "source": "queue", "target": "api"}]},
				 "workload": {"seed": 7, "warmupS": 1, "durationS": 11, "drainS": 120, "rps": 10,
				              "arrivalProcess": "deterministic"}}""".formatted(MAX_DELIVERIES, errorRate));
	}

}
