package io.archsim.model.upgrade;

import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.document.ArchitectureDocument;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Each upgrade step that changes a value notes it, by part and setting (ADR-0139): an API
 * price left unset, vCPUs pinned to whole cores, an interval raised to its floor. A value
 * left as written, and a step that only adds settings, note nothing.
 */
class UpgradeChangesTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final String PINNED = "siblingSpeed: set to 1 for the design by the upgrade to schema 1.11, so"
			+ " its vCPUs stay whole cores, as before; clear it to count them as hyperthread pairs, the default from"
			+ " 1.11.";

	private static final String MAIL_UNSET = "mail.costPerMillionRequests: 0 left unset by the upgrade to schema 1.9,"
			+ " which reads an older design's 0 as no price set; the API now costs its technology preset's price, or is"
			+ " left out of the cost. Set 0 again if it is free.";

	@Test
	void toCurrent_anApiPricedAtZeroBeforeOnePointNine_notesThePriceLeftUnsetAndTheWholeCores() {
		Upgraded upgraded = Upgrades.toCurrent(api("1.8", "\"costPerMillionRequests\": 0"));

		assertThat(upgraded.changes()).containsExactly(
				new UpgradeChange("mail", null, "costPerMillionRequests", MAIL_UNSET),
				new UpgradeChange(null, null, "siblingSpeed", PINNED));
	}

	@Test
	void toCurrent_anApiPricedAtZeroMarkedAssumed_notesNothingOfItsPrice() {
		ObjectNode design = api("1.8", "\"costPerMillionRequests\": 0");
		design.putObject("provenance").putObject("nodes/mail/costPerMillionRequests").put("kind", "assumed");

		Upgraded upgraded = Upgrades.toCurrent(design);

		assertThat(upgraded.changes()).extracting(UpgradeChange::setting).containsExactly("siblingSpeed");
	}

	@Test
	void toCurrent_anApiWithAPrice_notesNothingOfItsPrice() {
		Upgraded upgraded = Upgrades.toCurrent(api("1.8", "\"costPerMillionRequests\": 100"));

		assertThat(upgraded.changes()).extracting(UpgradeChange::setting).containsExactly("siblingSpeed");
	}

	@Test
	void toCurrent_aDesignWithASiblingSpeedOfItsOwnBeforeOnePointEleven_notesNothing() {
		ObjectNode design = api("1.10", "\"costPerMillionRequests\": 100");
		((ObjectNode) design.get("architecture")).put("siblingSpeed", 0.5);

		assertThat(Upgrades.toCurrent(design).changes()).isEmpty();
	}

	@Test
	void toCurrent_aDocumentWithoutAnArchitecture_notesNothing() {
		ObjectNode document = (ObjectNode) JSON.readTree("{\"schemaVersion\": \"1.0\", \"workload\": {\"rps\": 5}}");

		assertThat(Upgrades.toCurrent(document).changes()).isEmpty();
	}

	@Test
	void toCurrent_intervalsUnderATenthOfASecond_notesEachRaiseByPartAndScenario() {
		Upgraded upgraded = Upgrades.toCurrent(periodic("1.11", "0.05", "1e-9", "0.075"));

		assertThat(upgraded.changes()).containsExactly(
				new UpgradeChange("api", null, "scaleIntervalS",
						"api.scaleIntervalS: 0.05 s raised to 0.1 s by the upgrade to schema 1.12, the shortest"
								+ " interval a periodic loop may have."),
				new UpgradeChange("cache", null, "snapshotIntervalS",
						"cache.snapshotIntervalS: 0.000000001 s raised to 0.1 s by the upgrade to schema 1.12, the"
								+ " shortest interval a periodic loop may have."),
				new UpgradeChange("api", "eager", "scaleIntervalS",
						"api.scaleIntervalS in scenario eager: 0.075 s raised to 0.1 s by the upgrade to schema 1.12,"
								+ " the shortest interval a periodic loop may have."));
	}

	@Test
	void toCurrent_intervalsLeftAsWritten_notesNothing() {
		// 0 and less stay refused, text stays text, and 0.1 s or more is kept
		Upgraded upgraded = Upgrades.toCurrent(periodic("1.11", "0", "\"0.05\"", "0.1"));

		assertThat(upgraded.changes()).isEmpty();
	}

	@Test
	void toCurrent_aCurrentDesign_notesNothing() {
		ObjectNode current = api(ArchitectureDocument.SCHEMA_VERSION, "\"costPerMillionRequests\": 0");

		assertThat(Upgrades.toCurrent(current).changes()).isEmpty();
	}

	@Test
	void changesOf_anOlderDesign_isWhatItsUpgradeChanged() {
		ObjectNode design = api("1.8", "\"costPerMillionRequests\": 0");

		assertThat(Upgrades.changesOf(design)).isEqualTo(Upgrades.toCurrent(design).changes());
	}

	@Test
	void changesOf_aDocumentThatCannotBeUpgraded_isNone() {
		assertThat(Upgrades.changesOf(JSON.readTree("{\"schemaVersion\": \"0.9\"}"))).isEmpty();
	}

	@Test
	void toJson_aScenariosChange_writesWhereItIsTheSettingAndTheSentence() {
		UpgradeChange note = new UpgradeChange("api", "eager", "scaleIntervalS", "raised");

		assertThat(note.toJson()).isEqualTo(JSON.readTree("""
				{"nodeId": "api", "scenarioId": "eager", "setting": "scaleIntervalS", "message": "raised"}"""));
	}

	@Test
	void toJson_theDesignsChange_writesNoPartOrScenario() {
		UpgradeChange note = new UpgradeChange(null, null, "siblingSpeed", "pinned");

		assertThat(note.toJson()).isEqualTo(JSON.readTree("""
				{"nodeId": null, "scenarioId": null, "setting": "siblingSpeed", "message": "pinned"}"""));
	}

	@Test
	void readAll_whatToJsonWrote_isTheSameChanges() {
		List<UpgradeChange> changes = Upgrades.toCurrent(periodic("1.11", "0.05", "1e-9", "0.075")).changes();

		assertThat(UpgradeChange.readAll(UpgradeChange.toJson(changes))).isEqualTo(changes);
	}

	@Test
	void readAll_aChangeWithoutAMessage_isRefused() {
		JsonNode written = JSON.readTree("[{\"nodeId\": \"api\", \"setting\": \"scaleIntervalS\"}]");

		assertThatIllegalArgumentException().isThrownBy(() -> UpgradeChange.readAll(written));
	}

	@Test
	void readAll_aMissingNode_isNoChanges() {
		assertThat(UpgradeChange.readAll(JSON.missingNode())).isEmpty();
	}

	@Test
	void noted_noChanges_leavesTheAnswerAsItIs() {
		ObjectNode answer = UpgradeChange.noted(JSON.createObjectNode().put("valid", true), List.of());

		assertThat(answer).isEqualTo(JSON.readTree("{\"valid\": true}"));
	}

	@Test
	void noted_aChange_addsItAsUpgrades() {
		UpgradeChange raised = new UpgradeChange("api", null, "scaleIntervalS", "raised");

		ObjectNode answer = UpgradeChange.noted(JSON.createObjectNode().put("valid", true), List.of(raised));

		assertThat(answer.get("upgrades")).isEqualTo(UpgradeChange.toJson(List.of(raised)));
	}

	private static ObjectNode api(String version, String config) {
		return (ObjectNode) JSON.readTree("""
				{"schemaVersion": "%s", "architecture": {"nodes": [
				{"id": "mail", "type": "external_api", "config": {%s}}], "edges": []}}""".formatted(version, config));
	}

	/**
	 * A design whose service scales and whose cache snapshots on intervals, with a
	 * scenario that sets the service's.
	 * @param version its schema version
	 * @param scale the service's interval, as JSON
	 * @param snapshot the cache's interval, as JSON
	 * @param scenario the scenario's interval for the service, as JSON
	 */
	private static ObjectNode periodic(String version, String scale, String snapshot, String scenario) {
		return (ObjectNode) JSON.readTree("""
				{"schemaVersion": "%s", "architecture": {"siblingSpeed": 1, "nodes": [
				 {"id": "api", "type": "service", "config": {"autoscaling": true, "scaleIntervalS": %s}},
				 {"id": "cache", "type": "cache", "config": {"persistence": "rdb", "snapshotIntervalS": %s}}],
				 "edges": []},
				 "scenarios": [{"id": "eager", "name": "Eager", "overrides": [
				  {"target": {"kind": "node", "id": "api"}, "path": "scaleIntervalS", "value": %s}]}]}"""
			.formatted(version, scale, snapshot, scenario));
	}

}
