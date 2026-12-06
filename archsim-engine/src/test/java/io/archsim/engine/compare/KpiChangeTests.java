package io.archsim.engine.compare;

import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import io.archsim.engine.report.RunSummary;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How a figure changed between two runs: about the same within 3% of the first, else
 * better or worse. A share of requests is judged on its side that was the smaller in the
 * first run, so a fall from 99.9% to 97.0% succeeding, thirty times the requests that did
 * not, is no longer about the same; and it is about the same when it moved within the
 * noise of the requests each run counted (ADR-0136).
 */
class KpiChangeTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final long MANY_REQUESTS = 10_000;

	/** A run that did not count its requests. */
	private static final long UNCOUNTED = 0;

	@Test
	void of_aSuccessRateThatFellFrom999To970_isWorse() {
		KpiChange change = KpiChange.of(Kpi.SUCCESS_RATE, shares(0.999, MANY_REQUESTS), shares(0.970, MANY_REQUESTS));

		assertThat(change.verdict()).isEqualTo(Verdict.WORSE);
	}

	@Test
	void of_aSuccessRateWhoseUnsuccessfulRequestsWentToNone_isBetter() {
		KpiChange change = KpiChange.of(Kpi.SUCCESS_RATE, shares(0.9931, MANY_REQUESTS), shares(1.0, MANY_REQUESTS));

		assertThat(change.verdict()).isEqualTo(Verdict.BETTER);
	}

	@Test
	void of_aSuccessRateThatRoseFrom20To22_isBetter() {
		KpiChange change = KpiChange.of(Kpi.SUCCESS_RATE, shares(0.20, UNCOUNTED), shares(0.22, UNCOUNTED));

		assertThat(change.verdict()).isEqualTo(Verdict.BETTER);
	}

	@Test
	void of_aSuccessRateWhoseSmallerSideMovedLessThan3Percent_isTheSame() {
		KpiChange change = KpiChange.of(Kpi.SUCCESS_RATE, shares(0.9, UNCOUNTED), shares(0.901, UNCOUNTED));

		assertThat(change.verdict()).isEqualTo(Verdict.SAME);
	}

	@Test
	void of_aSuccessRateThatMovedWithinTheNoiseOfItsRequests_isTheSame() {
		// about 1 request in 600 did not succeed, then about 4 in 1,440
		KpiChange change = KpiChange.of(Kpi.SUCCESS_RATE, shares(0.998, 600), shares(0.9975, 1440));

		assertThat(change.verdict()).isEqualTo(Verdict.SAME);
	}

	@Test
	void of_theSuccessAndErrorRatesWithinTheNoise_areBothTheSame() {
		List<Verdict> verdicts = verdicts(shares(0.998, 600), shares(0.9975, 1440));

		assertThat(verdicts).containsExactly(Verdict.SAME, Verdict.SAME);
	}

	@Test
	void of_theSuccessAndErrorRatesOfAFall_areBothWorse() {
		List<Verdict> verdicts = verdicts(shares(0.999, MANY_REQUESTS), shares(0.970, MANY_REQUESTS));

		assertThat(verdicts).containsExactly(Verdict.WORSE, Verdict.WORSE);
	}

	@Test
	void of_aTimeoutRateWithinTheNoiseOfItsRequests_isTheSame() {
		KpiChange change = KpiChange.of(Kpi.TIMEOUT_RATE, timeouts(0.002, 600), timeouts(0.0025, 1440));

		assertThat(change.verdict()).isEqualTo(Verdict.SAME);
	}

	@Test
	void of_aSuccessRateWithoutRequestsCounted_isJudgedOnItsSmallerSide() {
		KpiChange change = KpiChange.of(Kpi.SUCCESS_RATE, shares(0.995, UNCOUNTED), shares(0.999, UNCOUNTED));

		assertThat(change.verdict()).isEqualTo(Verdict.BETTER);
	}

	@Test
	void of_aSuccessRateOneRunDidNotCount_isJudgedOnItsSmallerSide() {
		KpiChange change = KpiChange.of(Kpi.SUCCESS_RATE, shares(0.998, 600), shares(0.9975, UNCOUNTED));

		assertThat(change.verdict()).isEqualTo(Verdict.WORSE);
	}

	@Test
	void of_aSuccessRateThatStayedWhole_isTheSame() {
		KpiChange change = KpiChange.of(Kpi.SUCCESS_RATE, shares(1.0, MANY_REQUESTS), shares(1.0, MANY_REQUESTS));

		assertThat(change.verdict()).isEqualTo(Verdict.SAME);
	}

	@Test
	void of_aLatencyWithin3Percent_isTheSame() {
		KpiChange change = KpiChange.of(Kpi.LATENCY_P95, latency(100.0), latency(102.0));

		assertThat(change.verdict()).isEqualTo(Verdict.SAME);
	}

	// the success and error rows of one comparison
	private static List<Verdict> verdicts(RunSummary first, RunSummary second) {
		return List.of(KpiChange.of(Kpi.SUCCESS_RATE, first, second).verdict(),
				KpiChange.of(Kpi.ERROR_RATE, first, second).verdict());
	}

	// a run whose requests that did not succeed all failed
	private static RunSummary shares(double successRate, long arrived) {
		return RunSummary.read(JSON.readTree("""
				{"latencyMs": {}, "failureBreakdown": [], "successRate": %s, "errorRate": %s, "arrived": %d}"""
			.formatted(successRate, 1 - successRate, arrived)));
	}

	private static RunSummary timeouts(double timeoutRate, long arrived) {
		return RunSummary.read(JSON.readTree("""
				{"latencyMs": {}, "failureBreakdown": [], "timeoutRate": %s, "arrived": %d}""".formatted(timeoutRate,
				arrived)));
	}

	private static RunSummary latency(double p95) {
		return RunSummary.read(JSON.readTree("""
				{"latencyMs": {"p95": %s}, "failureBreakdown": []}""".formatted(p95)));
	}

}
