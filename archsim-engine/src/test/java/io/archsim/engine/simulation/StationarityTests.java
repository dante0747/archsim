package io.archsim.engine.simulation;

import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import io.archsim.engine.report.RunReport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * Whether a sampled run reached a steady state: its measured window's halves agree, it
 * keeps up with its offered load, and nothing is still growing, nor a part's queue or a
 * queue's backlog rising fast enough to add to the wait by the end of the run the sample
 * answers for.
 */
class StationarityTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final String FLAT = "[400, 400, 400, 400, 400, 400, 400, 400, 400, 400, 400, 400]";

	/** A sample's length, the run it answers for when it answers for nothing longer. */
	private static final double SAMPLE_S = 12.0;

	/** A run that a twelve-second sample answers for. */
	private static final double RUN_S = 300.0;

	/** The longest run a design may ask for. */
	private static final double LONGEST_RUN_S = 3600.0;

	/** A queue whose halves agree within a fifth, rising by one request a second. */
	private static final String SLOWLY_RISING = "[100, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111]";

	@Test
	void judge_halvesThatAgree_reachedASteadyState() {
		SteadyState state = Stationarity.judge(report(1.0, SAMPLE_S, "[3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3]"), RUN_S);

		assertThat(state).isEqualTo(new SteadyState.Judged(0.0, 1.0, 0.0, List.of()));
		assertThat(state.reached()).isTrue();
	}

	@Test
	void judge_aQueueStillGrowing_didNotReachOne() {
		SteadyState state = Stationarity.judge(report(1.0, SAMPLE_S, "[0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11]"),
				SAMPLE_S);

		assertThat(state).isInstanceOfSatisfying(SteadyState.Judged.class,
				(judged) -> assertThat(judged.growing()).containsExactly("api.queueMean"));
		assertThat(state.reached()).isFalse();
	}

	@Test
	void judge_aQueueRisingSlowlyBeforeALongRunsEnd_didNotReachOne() {
		// 288 more requests waiting by the run's end, 720 ms more each at 400 a second
		SteadyState state = Stationarity.judge(report(1.0, SAMPLE_S, SLOWLY_RISING), RUN_S);

		assertThat(state).isInstanceOfSatisfying(SteadyState.Judged.class,
				(judged) -> assertThat(judged.growing()).containsExactly("api.queueMean"));
		assertThat(state.reached()).isFalse();
	}

	@Test
	void judge_aQueueRisingSlowlyAtItsRunsEnd_reachedASteadyState() {
		SteadyState state = Stationarity.judge(report(1.0, SAMPLE_S, SLOWLY_RISING), SAMPLE_S);

		assertThat(state.reached()).isTrue();
	}

	@Test
	void judge_aQueueRisingByLessThanTheP95MayDrift_reachedASteadyState() {
		// 2.88 more requests waiting by the run's end: 7.2 ms more each, under 60 ms
		SteadyState state = Stationarity.judge(
				report(1.0, SAMPLE_S, "[3, 3.01, 3.02, 3.03, 3.04, 3.05, 3.06, 3.07, 3.08, 3.09, 3.1, 3.11]"), RUN_S);

		assertThat(state.reached()).isTrue();
	}

	@Test
	void judge_aSmallQueueWanderingBeforeTheLongestRunsEnd_reachedASteadyState() {
		// its halves 0.1 apart: carried over an hour at 70 a second, a second more each
		SteadyState state = Stationarity.judge(sampleOf("""
				{"id": "api", "type": "service", "category": "compute", "label": "API", "summary": {},
				 "timeseries": {"queueMean": [0.2, 0.3, 0.2, 0.3, 0.2, 0.3, 0.3, 0.4, 0.3, 0.4, 0.3, 0.4],
				                "arrivalRps": [70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70]}}"""), LONGEST_RUN_S);

		assertThat(state.reached()).isTrue();
	}

	@Test
	void judge_aBacklogRisingSlowlyBeforeALongRunsEnd_namesItsLagOnce() {
		// 288 more messages by the run's end: 720 ms older each, above 15% of 100 ms
		SteadyState state = Stationarity.judge(sampleOf(backlog(SLOWLY_RISING, "{\"p95MessageAgeMs\": 100}")), RUN_S);

		assertThat(state).isInstanceOfSatisfying(SteadyState.Judged.class,
				(judged) -> assertThat(judged.growing()).containsExactly("kafka.lag"));
	}

	@Test
	void judge_aBacklogAddingLessThanItsMessageAgeMayDrift_reachedASteadyState() {
		// 720 ms older each by the run's end: under 15% of a 10 s age, over 15% of the
		// requests' 400 ms
		SteadyState state = Stationarity.judge(sampleOf(backlog(SLOWLY_RISING, "{\"p95MessageAgeMs\": 10000}")), RUN_S);

		assertThat(state.reached()).isTrue();
	}

	@Test
	void judge_aBacklogWithoutAMessageAge_isJudgedByItsHalvesAlone() {
		SteadyState state = Stationarity.judge(sampleOf(backlog(SLOWLY_RISING, "{}")), RUN_S);

		assertThat(state.reached()).isTrue();
	}

	@Test
	void judge_aQueueWithoutArrivals_isJudgedByItsHalvesAlone() {
		SteadyState state = Stationarity.judge(sampleOf("""
				{"id": "api", "type": "service", "category": "compute", "label": "API", "summary": {},
				 "timeseries": {"queueMean": %s}}""".formatted(SLOWLY_RISING)), RUN_S);

		assertThat(state.reached()).isTrue();
	}

	@Test
	void judge_replicasRisingSlowlyBeforeALongRunsEnd_areJudgedByTheirHalvesAlone() {
		SteadyState state = Stationarity.judge(sampleOf("""
				{"id": "api", "type": "service", "category": "compute", "label": "API", "summary": {},
				 "timeseries": {"replicas": %s, "arrivalRps": %s}}""".formatted(SLOWLY_RISING, FLAT)), RUN_S);

		assertThat(state.reached()).isTrue();
	}

	@Test
	void judge_fewerThanFourMeasuredBuckets_cannotJudge() {
		SteadyState state = Stationarity.judge(report(1.0, 4.9, "[]"), RUN_S);

		assertThat(state).isEqualTo(new SteadyState.Unjudged("too few time buckets to judge"));
		assertThat(state.reached()).isFalse();
	}

	@Test
	void judge_bucketsWithoutALength_failAsThePythonEngineDivides() {
		RunReport report = report(0.0, SAMPLE_S, "[]");

		assertThatExceptionOfType(ArithmeticException.class).isThrownBy(() -> Stationarity.judge(report, RUN_S))
			.withMessage("float division by zero");
	}

	// a service whose 400 requests a second wait in its queue
	private static RunReport report(double bucketS, double durationS, String queue) {
		return sample(bucketS, durationS, """
				{"id": "api", "type": "service", "category": "compute", "label": "API", "summary": {},
				 "timeseries": {"queueMean": %s, "arrivalRps": %s}}""".formatted(queue, FLAT));
	}

	// a message queue publishing 400 messages a second, whose backlog is also its queue
	private static String backlog(String lag, String summary) {
		return """
				{"id": "kafka", "type": "message_queue", "category": "messaging", "label": "Kafka", "summary": %s,
				 "timeseries": {"queueMean": %s, "lag": %s, "arrivalRps": %s}}""".formatted(summary, lag, lag, FLAT);
	}

	// a twelve-second sample of one part
	private static RunReport sampleOf(String node) {
		return sample(1.0, SAMPLE_S, node);
	}

	// a sample whose client sends and is served 400 requests a second at a p95 of 400 ms
	private static RunReport sample(double bucketS, double durationS, String node) {
		return RunReport.read(JSON.readTree("""
				{"summary": {"latencyMs": {}, "failureBreakdown": []}, "findings": [],
				 "provenance": {"resultDigest": "abc"}, "nodes": [%s],
				 "timeseries": {"bucketS": %s, "throughputRps": %s, "offeredRps": %s, "latencyP95Ms": %s},
				 "window": {"warmupS": 2.0, "durationS": %s}}""".formatted(node, bucketS, FLAT, FLAT, FLAT,
				durationS)));
	}

}
