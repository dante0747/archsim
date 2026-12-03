package io.archsim.benchmarks.campaign;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The service's own view of a repeat, from its {@code /stats}: where a request's time
 * went inside it, and its runtime's garbage-collection pauses.
 */
class ServerFiguresTests {

	/**
	 * java-mixed's service after a repeat: the handler, its own share and one dependency.
	 */
	private static final JsonNode STATS = JsonText.read("""
			{"requests": 25000, "cpuMsPerRequest": 0.3,
			 "gc": {"collections": 12, "pauseMs": 41.5, "collectors": ["G1 Young Generation"]},
			 "timings": {
			  "handler": {"count": 25000, "mean": 1.1, "median": 0.9, "p95": 2.4, "p99": 6.1},
			  "own": {"count": 25000, "mean": 0.4, "median": 0.3, "p95": 0.9, "p99": 3.2},
			  "db_read": {"count": 22500, "mean": 0.7, "median": 0.6, "p95": 1.6, "p99": 2.9}}}""");

	@Test
	void of_aServicesStats_keepsEachTimingsMedianAndTail() {
		ObjectNode server = ServerFigures.of(STATS).orElseThrow();

		assertThat(server.at("/timings/handler"))
			.isEqualTo(JsonText.read("{\"count\": 25000, \"median\": 0.9, \"p95\": 2.4, \"p99\": 6.1}"));
		assertThat(server.at("/timings/db_read/p95").doubleValue()).isEqualTo(1.6);
	}

	@Test
	void of_aServicesStats_keepsItsCollectionsAndTheirPauses() {
		ObjectNode server = ServerFigures.of(STATS).orElseThrow();

		assertThat(server.get("gc")).isEqualTo(JsonText.read("{\"collections\": 12, \"pauseMs\": 41.5}"));
	}

	// Node's runtime also says its longest pause
	@Test
	void of_aNodeService_keepsItsLongestPause() {
		JsonNode stats = JsonText
			.read("{\"gc\": {\"collections\": 30, \"pauseMs\": 22.0, \"max\": 4.5, \"p95\": 1.2}}");

		ObjectNode server = ServerFigures.of(stats).orElseThrow();

		assertThat(server.get("gc"))
			.isEqualTo(JsonText.read("{\"collections\": 30, \"pauseMs\": 22.0, \"maxMs\": 4.5}"));
	}

	@Test
	void of_pausesWithoutACount_haveNoCount() {
		ObjectNode server = ServerFigures.of(JsonText.read("{\"gc\": {\"pauseMs\": 3.0}}")).orElseThrow();

		assertThat(server.get("gc")).isEqualTo(JsonText.read("{\"collections\": null, \"pauseMs\": 3.0}"));
	}

	@Test
	void of_statsWithNeitherTimingsNorPauses_isNothing() {
		assertThat(ServerFigures.of(JsonText.read("{\"requests\": 1, \"cpuMsPerRequest\": 0.3}"))).isEmpty();
	}

}
