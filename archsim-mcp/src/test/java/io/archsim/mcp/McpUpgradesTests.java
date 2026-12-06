package io.archsim.mcp;

import java.io.IOException;
import java.time.Clock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.simulation.SimulationLimits;
import io.archsim.model.document.ArchitectureDocument;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code validate_design} and {@code simulate} answer for a design at an older schema
 * with what upgrading it changed, {@code upgrades} (ADR-0139), and for a current design
 * as before.
 */
@Timeout(60)
class McpUpgradesTests {

	private static final SimulationLimits LIMITS = new SimulationLimits(2_000_000, 120);

	@Test
	void validateDesign_aDesignSavedBeforeOnePointTwelve_answersWhatItsUpgradeChanged() throws IOException {
		JsonNode answer = call("validate_design", design("1.11", "0.05"));

		assertThat(answer.at("/upgrades/0/nodeId").stringValue()).isEqualTo("api");
		assertThat(answer.at("/upgrades/0/setting").stringValue()).isEqualTo("scaleIntervalS");
	}

	@Test
	void validateDesign_anOlderDesignItRefuses_answersItsIssuesAndWhatItsUpgradeChanged() throws IOException {
		ObjectNode design = (ObjectNode) design("1.11", "0.05");
		design.put("colour", "blue");

		JsonNode answer = call("validate_design", design);

		assertThat(answer.path("valid").asBoolean()).isFalse();
		assertThat(answer.at("/upgrades/0/setting").stringValue()).isEqualTo("scaleIntervalS");
	}

	@Test
	void validateDesign_aCurrentDesign_answersNoUpgrades() throws IOException {
		JsonNode answer = call("validate_design", design(ArchitectureDocument.SCHEMA_VERSION, "0.1"));

		assertThat(answer.has("upgrades")).isFalse();
	}

	@Test
	void simulate_aDesignSavedBeforeOnePointTwelve_answersWhatItsUpgradeChanged() throws IOException {
		JsonNode answer = call("simulate", design("1.11", "0.05"));

		assertThat(answer.at("/upgrades/0/message").stringValue())
			.startsWith("api.scaleIntervalS: 0.05 s raised to 0.1 s by the upgrade to schema 1.12");
	}

	// a tool's structured answer for a design
	private static JsonNode call(String tool, JsonNode document) throws IOException {
		try (McpSession session = McpSession.start(new McpSettings(null, LIMITS, Clock.systemUTC()))) {
			session.request("initialize", McpSession.JSON.readTree("""
					{"protocolVersion": "2025-06-18", "capabilities": {},
					 "clientInfo": {"name": "test", "version": "1"}}"""));
			session.notify("notifications/initialized");
			ObjectNode call = McpSession.JSON.createObjectNode().put("name", tool);
			call.putObject("arguments").set("document", document);
			return session.request("tools/call", call).at("/result/structuredContent");
		}
	}

	/**
	 * Clients calling a service that autoscales.
	 * @param version the design's schema version
	 * @param scaleIntervalS how often its autoscaler evaluates, in seconds, as JSON
	 */
	private static JsonNode design(String version, String scaleIntervalS) {
		return McpSession.JSON.readTree("""
				{"schemaVersion": "%s", "kind": "archsim.architecture", "metadata": {"name": "upgraded"},
				 "architecture": {"siblingSpeed": 1, "nodes": [{"id": "clients", "type": "traffic_source"},
				    {"id": "api", "type": "service", "config": {"autoscaling": true, "scaleIntervalS": %s}}],
				  "edges": [{"id": "clients-api", "source": "clients", "target": "api"}]},
				 "workload": {"rps": 50, "durationS": 5, "warmupS": 1}}""".formatted(version, scaleIntervalS));
	}

}
