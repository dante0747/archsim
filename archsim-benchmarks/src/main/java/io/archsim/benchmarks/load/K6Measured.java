package io.archsim.benchmarks.load;

import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.values.PythonValues;

/**
 * The window k6 measured, from its end-of-run summary: the latency of the requests that
 * succeeded, how many were sent, dropped, failed and succeeded, and the throughput. With
 * no request succeeding k6 still reports the latency trend, as zeros; that is no latency
 * at all, so the percentiles and the mean are None (run 4 recorded such repeats as 0 ms).
 * Where the summary has them, the window also breaks a request's time down: how long it
 * waited for its response, and how long k6 held it before sending.
 */
public final class K6Measured {

	/** The latency of the measured scenario's requests that succeeded. */
	private static final String SUCCEEDED = "http_req_duration{scenario:measure,expected_response:true}";

	/** The measured scenario's requests sent. */
	private static final String SENT = "http_reqs{scenario:measure}";

	/** The measured scenario's requests that failed ({@code passes}: the failures). */
	private static final String FAILED = "http_req_failed{scenario:measure}";

	/** The measured scenario's requests no virtual user was free to send. */
	private static final String DROPPED = "dropped_iterations{scenario:measure}";

	/**
	 * The time between sending a request that succeeded and reading its first byte back:
	 * the server's time, the network's and k6's own delay in reading it.
	 */
	private static final String WAITING = "http_req_waiting{scenario:measure,expected_response:true}";

	/** The time a request waited in k6 for a free connection before it was sent. */
	private static final String BLOCKED = "http_req_blocked{scenario:measure}";

	/** The time k6 spent opening a connection for a request. */
	private static final String CONNECTING = "http_req_connecting{scenario:measure}";

	private static final String P95 = "p(95)";

	private static final String WAITING_P95 = "waitingP95";

	private static final String WAITING_P99 = "waitingP99";

	private static final String BLOCKED_P95 = "blockedP95";

	private static final String CONNECTING_P95 = "connectingP95";

	/** The breakdown of a request's time: what a window has when the summary has it. */
	private static final List<String> BREAKDOWN = List.of(WAITING_P95, WAITING_P99, BLOCKED_P95, CONNECTING_P95);

	private K6Measured() {
	}

	/**
	 * A summary's measured window.
	 * @param summary k6's summary ({@code data.metrics})
	 * @param duration the seconds it measured
	 * @return {@code p50}, {@code p95}, {@code p99}, {@code mean}, {@code sent},
	 * {@code dropped}, {@code failed}, {@code succeeded}, {@code successRate} (None when
	 * nothing was attempted) and {@code throughputRps}; and where the summary has them,
	 * where the latency went: {@code waitingP95}, {@code waitingP99}, {@code blockedP95}
	 * and {@code connectingP95}
	 */
	public static ObjectNode of(JsonNode summary, int duration) {
		JsonNode succeeded = values(summary, SUCCEEDED);
		long sent = count(values(summary, SENT), "count");
		long dropped = count(values(summary, DROPPED), "count");
		long failed = count(values(summary, FAILED), "passes");
		long ok = count(succeeded, "count");
		long attempted = sent + dropped;
		JsonNode latency = (ok > 0) ? succeeded : JsonNodeFactory.instance.objectNode();
		ObjectNode measured = JsonNodeFactory.instance.objectNode();
		measured.set("p50", PythonValues.get(latency, "med"));
		measured.set("p95", PythonValues.get(latency, P95));
		measured.set("p99", PythonValues.get(latency, "p(99)"));
		measured.set("mean", PythonValues.get(latency, "avg"));
		measured.set("sent", PythonValues.integer(sent));
		measured.set("dropped", PythonValues.integer(dropped));
		measured.set("failed", PythonValues.integer(failed));
		measured.set("succeeded", PythonValues.integer(ok));
		measured.set("successRate",
				(attempted > 0) ? PythonValues.number((double) ok / attempted) : PythonValues.none());
		measured.set("throughputRps", PythonValues.number((double) ok / duration));
		return measured.setAll(breakdown(summary, ok, sent));
	}

	/**
	 * A window's figures without the breakdown of a request's time: what a calibration's
	 * low-load reference has always kept.
	 * @param window a window, as {@link #of} gives it
	 * @return a copy without {@code waitingP95}, {@code waitingP99}, {@code blockedP95}
	 * and {@code connectingP95}, its other figures in their order
	 */
	public static ObjectNode withoutBreakdown(ObjectNode window) {
		ObjectNode kept = window.deepCopy();
		BREAKDOWN.forEach(kept::remove);
		return kept;
	}

	// where the latency went; none in the summaries k6 wrote before the harness asked,
	// no wait when no request succeeded (k6 reports zeros then), and no time before
	// sending when nothing was sent
	private static ObjectNode breakdown(JsonNode summary, long succeeded, long sent) {
		ObjectNode breakdown = JsonNodeFactory.instance.objectNode();
		JsonNode waiting = values(summary, WAITING);
		if (succeeded > 0 && waiting.has(P95)) {
			breakdown.set(WAITING_P95, waiting.get(P95));
			breakdown.set(WAITING_P99, PythonValues.get(waiting, "p(99)"));
		}
		JsonNode blocked = values(summary, BLOCKED);
		if (sent > 0 && blocked.has(P95)) {
			breakdown.set(BLOCKED_P95, blocked.get(P95));
		}
		JsonNode connecting = values(summary, CONNECTING);
		if (sent > 0 && connecting.has(P95)) {
			breakdown.set(CONNECTING_P95, connecting.get(P95));
		}
		return breakdown;
	}

	private static JsonNode values(JsonNode summary, String metric) {
		return summary.path(metric).path("values");
	}

	// int() of a count k6 wrote
	private static long count(JsonNode values, String key) {
		return (long) values.path(key).asDouble(0);
	}

}
