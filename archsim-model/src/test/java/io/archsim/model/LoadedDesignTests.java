package io.archsim.model;

import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.upgrade.UpgradeChange;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An answer about a loaded design carries what upgrading it changed, as {@code upgrades},
 * only when the upgrade changed something (ADR-0139).
 */
class LoadedDesignTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final ObjectNode CURRENT = (ObjectNode) JSON.readTree("{\"schemaVersion\": \"1.12\"}");

	@Test
	void withUpgrades_anUpgradeThatChangedAValue_addsItsNotesToTheAnswer() {
		LoadedDesign loaded = new LoadedDesign(DesignDocuments.load(CURRENT),
				List.of(new UpgradeChange("api", null, "scaleIntervalS", "raised")));

		ObjectNode answer = loaded.withUpgrades(JSON.createObjectNode().put("valid", true));

		assertThat(answer).isEqualTo(JSON.readTree("""
				{"valid": true, "upgrades": [
				 {"nodeId": "api", "scenarioId": null, "setting": "scaleIntervalS", "message": "raised"}]}"""));
	}

	@Test
	void withUpgrades_anUpgradeThatChangedNothing_leavesTheAnswerAsItIs() {
		LoadedDesign loaded = new LoadedDesign(DesignDocuments.load(CURRENT), List.of());

		ObjectNode answer = loaded.withUpgrades(JSON.createObjectNode().put("valid", true));

		assertThat(answer).isEqualTo(JSON.readTree("{\"valid\": true}"));
	}

}
