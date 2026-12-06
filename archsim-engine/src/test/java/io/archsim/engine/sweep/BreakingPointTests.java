package io.archsim.engine.sweep;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import io.archsim.engine.scenario.ScenarioResolver;
import io.archsim.engine.simulator.Simulator;
import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.issue.DocumentInvalidException;
import io.archsim.model.pricing.PriceSnapshots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * What the recorded sweeps cannot show: a step that fails while others run at once, and a
 * design with a queue, which the frozen engine had no message figures for.
 */
class BreakingPointTests {

	private static final JsonNode DESIGN = JsonMapper.builder().build().readTree("""
			{"schemaVersion": "1.7", "kind": "archsim.architecture", "metadata": {"name": "case"},
			 "architecture": {"autoSize": false,
			   "nodes": [{"id": "clients", "type": "traffic_source", "config": {}},
			             {"id": "api", "type": "external_api",
			              "config": {"latencyMs": {"kind": "constant", "value": 20}}}],
			   "edges": [{"id": "clients-api", "source": "clients", "target": "api"}]},
			 "workload": {"seed": 7, "warmupS": 1, "durationS": 6, "rps": 100}}""");

	/**
	 * Clients publishing to a queue whose 4 consumers take 10 ms a message, so it keeps
	 * up with 400 messages a second, its messages to be processed within half a second.
	 */
	private static final JsonNode QUEUE_FALLING_BEHIND = JsonMapper.builder().build().readTree("""
			{"schemaVersion": "1.12", "kind": "archsim.architecture", "metadata": {"name": "case"},
			 "objectives": {"messageAgeP95Ms": 500},
			 "architecture": {"autoSize": false,
			   "nodes": [{"id": "clients", "type": "traffic_source", "config": {}},
			             {"id": "queue", "type": "message_queue",
			              "config": {"consumers": 4, "consumerTimeMs": {"kind": "constant", "value": 10}}}],
			   "edges": [{"id": "clients-queue", "source": "clients", "target": "queue"}]},
			 "workload": {"seed": 7, "warmupS": 1, "durationS": 6, "rps": 100}}""");

	private final BreakingPoint breakingPoint = new BreakingPoint(
			new Simulator(StandardComponents.registry(), PriceSnapshots.shipped()),
			new ScenarioResolver(StandardComponents.registry(), PriceSnapshots.shipped()), 4);

	@Test
	void sweep_stepsLongerThanARunMayLast_throwsTheStepsRefusal() {
		// the schema holds a run to an hour, so every step of 3,601 s is refused
		SweepRequest request = SweepRequest.of(null).withTiming(3601, 5);

		assertThatExceptionOfType(DocumentInvalidException.class)
			.isThrownBy(() -> this.breakingPoint.sweep(DESIGN, request));
	}

	@Test
	void sweep_aQueueWhoseMessagesWaitPastTheirObjective_findsTheKneeBeforeItsConsumersFallBehind() {
		SweepRequest request = SweepRequest.of(null).withRange(new SweepRange(200, 800)).withSteps(4).withTiming(10, 2);

		Knee knee = this.breakingPoint.sweep(QUEUE_FALLING_BEHIND, request).analysis().knee();

		assertThat(knee).extracting(Knee::bound, Knee::met, Knee::missed)
			.containsExactly(Knee.Bound.INTERPOLATED, 400.0, 600.0);
	}

}
