package io.archsim.engine.simulator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestInstance.Lifecycle;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import io.archsim.engine.report.ReportDigest;
import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.pricing.PriceSnapshots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * A run that asks for them reports, in its {@code cpuQueues}, each sized part's CPU
 * queue: the mean number of pieces of its CPU work waiting for a free executor over the
 * window. A part on one core, fed at random with work of a constant size, queues as an
 * M/D/1 queue does, ρ² / (2(1 − ρ)) waiting on average (Pollaczek and Khinchine). A part
 * without a CPU size is left out, a run that does not ask has no {@code cpuQueues}, and
 * asking changes neither the run's figures nor its result digest.
 */
@TestInstance(Lifecycle.PER_CLASS)
class CpuQueueTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final RunRequest ASKING = RunRequest.of(null).withCpuQueues();

	/** M/D/1 at 80% busy: 0.64 / 0.4. */
	private static final double SERVICE_QUEUE = 1.6;

	/** M/D/1 at 50% busy: 0.25 / 1. */
	private static final double DATABASE_QUEUE = 0.25;

	/**
	 * Four standard deviations of the service's ten-minute runs across twelve seeds,
	 * whose mean is 1.599 and standard deviation 0.046.
	 */
	private static final double SERVICE_TOLERANCE = 0.19;

	/**
	 * Four standard deviations of the database's ten-minute runs across twelve seeds,
	 * whose mean is 0.2502 and standard deviation 0.0042.
	 */
	private static final double DATABASE_TOLERANCE = 0.02;

	private final Simulator simulator = new Simulator(StandardComponents.registry(), PriceSnapshots.shipped());

	private final JsonNode service = run(service("\"cpuCores\": 1, "), ASKING);

	private final JsonNode database = run(database(), ASKING);

	private final JsonNode unsized = run(service(""), ASKING);

	private final JsonNode unasked = run(service("\"cpuCores\": 1, "), RunRequest.of(null));

	@Test
	void run_aServiceOnOneCoreFedAtRandom_queuesItsCpuWorkAsAnMd1Queue() {
		double queue = this.service.at("/cpuQueues/api").asDouble();

		assertThat(queue).isCloseTo(SERVICE_QUEUE, within(SERVICE_TOLERANCE));
	}

	@Test
	void run_aDatabaseOnOneCoreFedAtRandom_queuesItsCpuWorkAsAnMd1Queue() {
		double queue = this.database.at("/cpuQueues/db").asDouble();

		assertThat(queue).isCloseTo(DATABASE_QUEUE, within(DATABASE_TOLERANCE));
	}

	@Test
	void run_aCacheWithMoreThreadsThanCores_queuesItsCommands() {
		double queue = run(cache(), ASKING).at("/cpuQueues/cache").asDouble();

		assertThat(queue).isPositive();
	}

	@Test
	void run_aPartWithoutACpuSize_isLeftOut() {
		assertThat(this.unsized.get("cpuQueues").has("api")).isFalse();
	}

	@Test
	void run_aRunThatDoesNotAsk_hasNoCpuQueues() {
		assertThat(this.unasked.has("cpuQueues")).isFalse();
	}

	@Test
	void run_askingForThem_leavesTheRunsFiguresAndResultDigestAsTheyAre() {
		assertThat(this.service.get("nodes")).isEqualTo(this.unasked.get("nodes"));
		assertThat(digest(this.service)).isEqualTo(digest(this.unasked)).isEqualTo(ReportDigest.ofResult(this.service));
	}

	private JsonNode run(String design, RunRequest request) {
		return this.simulator.run(JSON.readTree(design), request);
	}

	/**
	 * A service fed 80 requests a second at random, each 10 ms of its CPU, with handlers
	 * enough that none waits for one: ten minutes measured.
	 * @param cpu its CPU size followed by a comma, or nothing for none
	 */
	private static String service(String cpu) {
		return """
				{"schemaVersion": "1.10", "kind": "archsim.architecture", "metadata": {"name": "cpu-queue"},
				 "architecture": {"autoSize": false, "nodes": [{"id": "clients", "type": "traffic_source"},
				    {"id": "api", "type": "service", "config": {"replicas": 1, "workersPerReplica": 64, %s
				      "serviceTimeMs": {"kind": "constant", "value": 10}}}],
				  "edges": [{"id": "clients-api", "source": "clients", "target": "api"}]},
				 "workload": {"rps": 80, "durationS": 605, "warmupS": 5}}""".formatted(cpu);
	}

	// a database on one core, all of its 5 ms reads on its CPU, fed 100 reads a second at
	// random by a service without a CPU size: ten minutes measured
	private static String database() {
		return """
				{"schemaVersion": "1.10", "kind": "archsim.architecture", "metadata": {"name": "cpu-queue-db"},
				 "architecture": {"autoSize": false, "nodes": [{"id": "clients", "type": "traffic_source"},
				    {"id": "api", "type": "service", "config": {"workersPerReplica": 2000,
				      "serviceTimeMs": {"kind": "constant", "value": 1}}},
				    {"id": "db", "type": "database", "config": {"cpuCores": 1, "cpuShare": 1, "maxConnections": 400,
				      "readServiceTimeMs": {"kind": "constant", "value": 5}}}],
				  "edges": [{"id": "clients-api", "source": "clients", "target": "api"},
				    {"id": "api-db", "source": "api", "target": "db"}]},
				 "workload": {"rps": 100, "readRatio": 1, "durationS": 605, "warmupS": 5}}""";
	}

	// a cache of four threads on one core, behind a service without a CPU size
	private static String cache() {
		return """
				{"schemaVersion": "1.10", "kind": "archsim.architecture", "metadata": {"name": "cpu-queue-cache"},
				 "architecture": {"autoSize": false, "nodes": [{"id": "clients", "type": "traffic_source"},
				    {"id": "api", "type": "service", "config": {"workersPerReplica": 2000}},
				    {"id": "cache", "type": "cache", "config": {"technology": "memcached", "shards": 1,
				      "cpuCores": 1, "concurrency": 4, "hitRatio": 1, "queueCapacity": 5000,
				      "serviceTimeMs": {"kind": "constant", "value": 1}}}],
				  "edges": [{"id": "clients-api", "source": "clients", "target": "api"},
				    {"id": "api-cache", "source": "api", "target": "cache"}]},
				 "workload": {"rps": 600, "readRatio": 1, "durationS": 30, "warmupS": 5}}""";
	}

	private static String digest(JsonNode report) {
		return report.at("/provenance/resultDigest").stringValue();
	}

}
