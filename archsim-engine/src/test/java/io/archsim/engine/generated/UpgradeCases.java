package io.archsim.engine.generated;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.upgrade.Upgraded;
import io.archsim.model.upgrade.Upgrades;

/**
 * The upgrade cases the web app's editor is held to (ADR-0139): each a design at an older
 * schema, with what the model's upgrade makes of it and what it says it changed, so the
 * editor's steps change the same values and say the same words.
 */
final class UpgradeCases {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private UpgradeCases() {
	}

	/**
	 * The cases, each with the model's upgrade of it.
	 * @return the cases, in order
	 */
	static ArrayNode all() {
		ArrayNode cases = NODES.arrayNode();
		pricesAndCores(cases);
		cases.add(upgraded("intervals under a tenth of a second raised", """
				{"schemaVersion": "1.11", "architecture": {"siblingSpeed": 1, "nodes": [
				 {"id": "api", "type": "service", "config": {"autoscaling": true, "scaleIntervalS": 0.05}},
				 {"id": "pool", "type": "kubernetes_cluster", "config": {"scanIntervalS": 0.01}},
				 {"id": "cache", "type": "cache", "config": {"snapshotIntervalS": 1e-7}},
				 {"id": "slow", "type": "service", "config": {"scaleIntervalS": 15}},
				 {"id": "off", "type": "service", "config": {"scaleIntervalS": 0}},
				 {"id": "text", "type": "service", "config": {"scaleIntervalS": "0.05"}}], "edges": []},
				 "scenarios": [{"id": "eager", "name": "Eager", "overrides": [
				  {"target": {"kind": "node", "id": "api"}, "path": "scaleIntervalS", "value": 0.075},
				  {"target": {"kind": "node", "id": "api"}, "path": "replicas", "value": 0.05},
				  {"target": {"kind": "edge", "id": "api-db"}, "path": "scaleIntervalS", "value": 0.05}]}]}"""));
		cases.add(upgraded("a design at the current schema left as it is", """
				{"schemaVersion": "1.12", "architecture": {"nodes": [
				 {"id": "mail", "type": "external_api", "config": {"costPerMillionRequests": 0}}], "edges": []}}"""));
		return cases;
	}

	// the cases of the steps to 1.9 and 1.11: API prices and whole cores
	private static void pricesAndCores(ArrayNode cases) {
		cases.add(upgraded("API prices of 0 left unset, but for one a person stated", """
				{"schemaVersion": "1.8", "architecture": {"siblingSpeed": 1, "nodes": [
				 {"id": "mail", "type": "external_api", "config": {"costPerMillionRequests": 0}},
				 {"id": "sms", "type": "external_api", "config": {"costPerMillionRequests": 7500}},
				 {"id": "push", "type": "external_api", "config": {"costPerMillionRequests": 0}},
				 {"id": "api", "type": "service", "config": {"costPerMillionRequests": 0}}], "edges": []},
				 "provenance": {"nodes/push/costPerMillionRequests": {"kind": "assumed"}}}"""));
		cases.add(upgraded("vCPUs pinned to whole cores", """
				{"schemaVersion": "1.10", "architecture": {"nodes": [
				 {"id": "api", "type": "service", "config": {"cpuCores": 4}}], "edges": []}}"""));
		cases.add(upgraded("a sibling speed of the design's own kept", """
				{"schemaVersion": "1.10", "architecture": {"siblingSpeed": 0.5, "nodes": [], "edges": []}}"""));
	}

	// a case: its design, the upgraded document and the notes on what changed
	private static ObjectNode upgraded(String name, String design) {
		JsonNode raw = JSON.readTree(design);
		Upgraded upgraded = Upgrades.toCurrent(raw);
		ObjectNode upgradeCase = NODES.objectNode().put("name", name);
		upgradeCase.set("design", raw);
		upgradeCase.set("document", upgraded.document());
		ArrayNode upgrades = upgradeCase.putArray("upgrades");
		upgraded.changes().forEach((change) -> upgrades.add(change.toJson()));
		return upgradeCase;
	}

}
