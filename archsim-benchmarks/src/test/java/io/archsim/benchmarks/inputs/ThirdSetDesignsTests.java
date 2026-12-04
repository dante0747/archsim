package io.archsim.benchmarks.inputs;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.JsonText;
import io.archsim.benchmarks.designs.Designs;
import io.archsim.benchmarks.designs.Simulations;
import io.archsim.benchmarks.experiments.Experiments;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The third held-out set's inputs and designs (ADR-0129) from two calibration passes
 * ({@link HeldOutDesigns}): each service's CPUs and workers, the connections PostgreSQL
 * serves at once, the traffic, and pg-bursty's wave at a measured step. They are sealed,
 * so none has a kept calibration to read.
 */
class ThirdSetDesignsTests {

	// java-narrow has one CPU where its runtime has two; Tomcat's threads and Go's
	// goroutines stay their runtime's
	@ParameterizedTest
	@CsvSource({ "java-small-heap, java, 2, 200", "java-narrow, java, 1, 200", "go-pool-6, go, 2, 4096" })
	void design_aJavaOrGoService_hasItsExperimentsCpusAndItsRuntimesWorkers(String experiment, String technology,
			int cpus, int workers) {
		JsonNode api = HeldOutDesigns.node(HeldOutDesigns.design(experiment), "api");

		assertThat(List.of(api.get("technology").stringValue(), api.get("cpuCores").intValue(),
				api.get("workersPerReplica").intValue(), api.get("blockingDownstream").booleanValue()))
			.containsExactly(technology, cpus, workers, true);
	}

	@ParameterizedTest
	@ValueSource(strings = { "pg-read", "pg-bursty" })
	void design_aNodeService_isOneEventLoopOnOneCpu(String experiment) {
		JsonNode api = HeldOutDesigns.node(HeldOutDesigns.design(experiment), "api");

		assertThat(List.of(api.get("technology").stringValue(), api.get("processesPerReplica").intValue(),
				api.get("cpuCores").intValue()))
			.containsExactly("nodejs", 1, 1);
	}

	// the collections its calibration counts, on java-small-heap's runtime as on any
	@ParameterizedTest
	@ValueSource(strings = { "java-small-heap", "java-narrow", "go-pool-6" })
	void design_aJavaOrGoService_pausesForTheCollectionsItsCalibrationCounted(String experiment) {
		JsonNode api = HeldOutDesigns.node(HeldOutDesigns.design(experiment), "api");

		assertThat(List.of(api.path("gcPauseMs").asDouble(0), api.path("gcEveryRequests").asDouble(0)))
			.allSatisfy((value) -> assertThat(value).isPositive());
	}

	// its passes time no write: no write path and no commit flush to derive
	@Test
	void inputs_pgRead_haveNoWriteAndNoCommitFlush() {
		ObjectNode inputs = HeldOutDesigns.inputs("pg-read");

		assertThat(inputs.propertyNames()).doesNotContain("writeServiceTimeMs", "commitFlushMs");
	}

	// go-pool-6's service holds six connections, every other one ten
	@ParameterizedTest
	@CsvSource({ "java-small-heap, 10", "java-narrow, 10", "go-pool-6, 6", "pg-read, 10", "pg-bursty, 10" })
	void design_anExperimentOfTheThirdSet_givesPostgresqlItsServicesPool(String experiment, int connections) {
		JsonNode database = HeldOutDesigns.node(HeldOutDesigns.design(experiment), "db");

		assertThat(database.get("maxConnections").intValue()).isEqualTo(connections);
	}

	// uniform over pg-mixed's 100,000 rows; pg-read reads only
	@ParameterizedTest
	@CsvSource({ "java-small-heap, 0.9", "java-narrow, 0.9", "go-pool-6, 0.5", "pg-read, 1.0", "pg-bursty, 0.9" })
	void design_anExperimentOfTheThirdSet_hasItsTrafficsKeysSkewAndMix(String experiment, double reads) {
		JsonNode workload = HeldOutDesigns.design(experiment).get("workload");

		assertThat(List.of(workload.get("keyCount").intValue(), workload.get("keySkew").doubleValue(),
				workload.get("readRatio").doubleValue()))
			.containsExactly(100_000, 0.0, reads);
	}

	@ParameterizedTest
	@ValueSource(strings = { "java-small-heap", "java-narrow", "go-pool-6", "pg-read", "pg-bursty" })
	void simulate_aDesignOfTheThirdSet_servesEveryRequestOnABusyService(String experiment) {
		JsonNode simulated = Simulations.onTheEngine().simulate(HeldOutDesigns.design(experiment));

		assertThat(simulated.get("successRate").doubleValue()).isEqualTo(1.0);
		assertThat(simulated.at("/resources/api/cores").doubleValue()).isPositive();
		assertThat(simulated.at("/resources/db/cores").doubleValue()).isPositive();
	}

	// a measured step's design sends pg-bursty's wave, as k6 does; the engine serves all
	@Test
	void simulate_pgBurstysStep_servesEveryRequestOfItsWave() {
		ObjectNode inputs = HeldOutDesigns.inputs("pg-bursty");
		((ObjectNode) inputs.get("clientLinkLatencyMs")).put("value", 0.2);
		ObjectNode design = Designs.design(Experiments.standard().get("pg-bursty"), inputs, JsonText.read("100"),
				Designs.Window.STEP);

		JsonNode simulated = Simulations.onTheEngine().simulate(design);

		assertThat(design.at("/workload/pattern/kind").stringValue()).isEqualTo("trace");
		assertThat(simulated.get("successRate").doubleValue()).isEqualTo(1.0);
	}

}
