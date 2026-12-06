package io.archsim.engine.sweep;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import io.archsim.engine.report.RunReport;
import io.archsim.model.document.Objectives;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A load sweep's step: what its run measured, and whether it meets the objectives the run
 * verdict judges, but its throughput: its latency, its availability counting the messages
 * its requests lost, and, for a design with a queue, its messages' age (ADR-0137).
 */
class SweepRowTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final Objectives OBJECTIVES = new Objectives(300.0, 500.0, 0.999, 2000.0, null);

	private static final Objectives AVAILABILITY = new Objectives(null, null, 0.999, null, null);

	private static final Objectives MESSAGE_AGE = new Objectives(null, null, null, null, 1000.0);

	private static final Objectives AVAILABILITY_AND_MESSAGE_AGE = new Objectives(null, null, 0.999, null, 1000.0);

	@Test
	void of_aStepsReport_readsItsFiguresAndTheFirstBottlenecksPart() {
		RunReport report = RunReport.read(JSON.readTree("""
				{"summary": {"latencyMs": {"p50": 40.0, "p95": 90.0, "p99": 120.0}, "offeredRps": 401.5,
				             "throughputRps": 398.5, "successRate": 0.99, "failureBreakdown": []},
				 "findings": [{"kind": "hot_key", "nodeId": "api"}, {"kind": "bottleneck", "nodeId": "db"},
				              {"kind": "bottleneck", "nodeId": "api"}],
				 "nodes": [{"id": "api", "type": "service", "category": "compute", "label": "API", "summary": {}},
				         {"id": "db", "type": "database", "category": "storage",
				            "label": "Orders DB", "summary": {}}],
				 "provenance": {"resultDigest": "abc"},
				 "timeseries": {"bucketS": 1.0},
				 "window": {"warmupS": 2.0, "durationS": 12.0}}"""));

		SweepRow row = SweepRow.of(400.0, report);

		assertThat(row).isEqualTo(
				new SweepRow(400.0, 401.5, 398.5, 40.0, 90.0, 120.0, null, 0.99, null, null, null, "Orders DB", "abc"));
	}

	@Test
	void of_aStepOfADesignWithAQueue_readsItsLostMessagesAvailabilityAndMessageAge() {
		RunReport report = RunReport.read(JSON.readTree("""
				{"summary": {"latencyMs": {"p50": 4.0, "p95": 9.0, "p99": 12.0}, "offeredRps": 100.0,
				             "throughputRps": 100.0, "successRate": 1.0, "failureBreakdown": [],
				             "lostMessages": 30, "availability": 0.97, "messageAgeP95Ms": 2500.0},
				 "findings": [], "nodes": [], "provenance": {"resultDigest": "abc"},
				 "timeseries": {"bucketS": 1.0}, "window": {"warmupS": 2.0, "durationS": 12.0}}"""));

		SweepRow row = SweepRow.of(100.0, report);

		assertThat(row).extracting(SweepRow::lostMessages, SweepRow::availability, SweepRow::messageAgeP95)
			.containsExactly(30L, 0.97, 2500.0);
	}

	@Test
	void meets_aStepNotCompleted_cannotSay() {
		assertThat(row(null, 90.0, 0.999).meets(OBJECTIVES)).isNull();
	}

	@Test
	void meets_figuresOnTheirTargets_meetThem() {
		assertThat(row(100.0, 300.0, 0.999).meets(OBJECTIVES)).isTrue();
	}

	@Test
	void meets_aStepBelowTheThroughputTarget_isNotJudgedOnIt() {
		assertThat(row(100.0, 90.0, 1.0).meets(OBJECTIVES)).isTrue();
	}

	@Test
	void meets_aStepWithoutAP95_missesAP95Target() {
		assertThat(row(100.0, null, 1.0).meets(OBJECTIVES)).isFalse();
	}

	@Test
	void meets_aStepWithoutAQueueBelowTheAvailability_missesIt() {
		assertThat(row(100.0, 90.0, 0.99).meets(AVAILABILITY)).isFalse();
	}

	@Test
	void meets_aStepOfADesignWithAQueueWithinItsObjectives_meetsThem() {
		assertThat(queued(0, 1.0, 500.0).meets(AVAILABILITY_AND_MESSAGE_AGE)).isTrue();
	}

	@Test
	void meets_aStepWhoseRequestsSucceededButLostMessages_missesTheAvailability() {
		// every request succeeded, and 3 in 100 lost their message
		assertThat(queued(3, 0.97, 500.0).meets(AVAILABILITY)).isFalse();
	}

	@Test
	void meets_aStepWhoseMessagesWaitedPastTheirObjective_missesIt() {
		assertThat(queued(0, 1.0, 2500.0).meets(MESSAGE_AGE)).isFalse();
	}

	@Test
	void meets_aStepWhoseQueueProcessedNoMessage_missesTheMessageAge() {
		assertThat(queued(0, 1.0, null).meets(MESSAGE_AGE)).isFalse();
	}

	@Test
	void meets_aStepOfADesignWithoutAQueue_isNotJudgedOnMessageAge() {
		assertThat(row(100.0, 90.0, 1.0).meets(MESSAGE_AGE)).isTrue();
	}

	private static SweepRow row(@Nullable Double throughput, @Nullable Double p95, double successRate) {
		return new SweepRow(100.0, 100.0, throughput, null, p95, 120.0, p95, successRate, null, null, null, null,
				"abc");
	}

	// a completed step of a design with a queue, every request succeeding
	private static SweepRow queued(long lostMessages, double availability, @Nullable Double messageAgeP95) {
		return new SweepRow(100.0, 100.0, 100.0, null, 90.0, 120.0, 90.0, 1.0, lostMessages, availability,
				messageAgeP95, null, "abc");
	}

}
