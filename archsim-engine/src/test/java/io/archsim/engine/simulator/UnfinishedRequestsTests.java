package io.archsim.engine.simulator;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.pricing.PriceSnapshots;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A run whose drain ends before its measured requests do says so: they count against its
 * success rate, and its latency percentiles leave them out.
 */
class UnfinishedRequestsTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final Simulator simulator = new Simulator(StandardComponents.registry(), PriceSnapshots.shipped());

	@Test
	void run_aDrainThatEndsBeforeItsRequests_findsTheRequestsStillOpen() {
		JsonNode report = this.simulator.run(clientsCallingASlowApi(", \"drainS\": 1"), RunRequest.of(null));

		long outstanding = report.at("/summary/outstanding").longValue();
		assertThat(outstanding).isPositive();
		assertThat(unfinished(report)).hasValueSatisfying(
				(finding) -> assertThat(finding.at("/evidence/outstanding").longValue()).isEqualTo(outstanding));
	}

	@Test
	void run_theAutomaticDrain_leavesNoRequestOpenAndFindsNone() {
		JsonNode report = this.simulator.run(clientsCallingASlowApi(""), RunRequest.of(null));

		assertThat(report.at("/summary/outstanding").longValue()).isZero();
		assertThat(unfinished(report)).isEmpty();
	}

	private static Optional<JsonNode> unfinished(JsonNode report) {
		return report.required("findings")
			.valueStream()
			.filter((finding) -> "unfinished".equals(finding.path("kind").stringValue()))
			.findFirst();
	}

	// clients calling an API that answers after 2 s, ten a second for 6 s, and the
	// workload's drain, if it sets one
	private static JsonNode clientsCallingASlowApi(String drain) {
		return JSON.readTree("""
				{"schemaVersion": "1.12", "kind": "archsim.architecture", "metadata": {"name": "case"},
				 "architecture": {"autoSize": false,
				   "nodes": [{"id": "clients", "type": "traffic_source", "config": {}},
				             {"id": "api", "type": "external_api",
				              "config": {"latencyMs": {"kind": "constant", "value": 2000}}}],
				   "edges": [{"id": "clients-api", "source": "clients", "target": "api"}]},
				 "workload": {"seed": 7, "warmupS": 1, "durationS": 6, "rps": 10,
				              "arrivalProcess": "deterministic"%s}}""".formatted(drain));
	}

}
