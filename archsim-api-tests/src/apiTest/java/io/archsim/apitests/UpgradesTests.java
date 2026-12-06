package io.archsim.apitests;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A design at an older schema answers with what upgrading it changed, {@code upgrades},
 * each {@code {nodeId, scenarioId, setting, message}} (ADR-0139): when it is imported and
 * when it is validated. A current design's answers have none.
 */
@ApiTest(Profile.LOCAL)
class UpgradesTests {

	/** A design of schema 1.8 with a third-party API priced at 0. */
	private static final JsonNode PRICED_AT_ZERO = Json.parse("""
			{"schemaVersion": "1.8", "kind": "archsim.architecture", "metadata": {"name": "Old"},
			 "architecture": {"nodes": [
			  {"id": "mail", "type": "external_api", "config": {"costPerMillionRequests": 0}}], "edges": []}}""");

	/** What upgrading it changes, as the API answers it. */
	private static final JsonNode CHANGES = Json.parse("""
			[{"nodeId": "mail", "scenarioId": null, "setting": "costPerMillionRequests",
			  "message": "mail.costPerMillionRequests: 0 left unset by the upgrade to schema 1.9, which reads an \
			older design's 0 as no price set; the API now costs its technology preset's price, or is left out of \
			the cost. Set 0 again if it is free."},
			 {"nodeId": null, "scenarioId": null, "setting": "siblingSpeed",
			  "message": "siblingSpeed: set to 1 for the design by the upgrade to schema 1.11, so its vCPUs stay \
			whole cores, as before; clear it to count them as hyperthread pairs, the default from 1.11."}]""");

	@Test
	void importDesign_ofAnOlderDesign_answersWhatItsUpgradeChanged(ApiClient client) {
		ApiResponse imported = client.post("/projects/import", PRICED_AT_ZERO);

		assertThat(imported.status()).isEqualTo(201);
		assertThat(imported.json().get("upgrades")).isEqualTo(CHANGES);
	}

	@Test
	void validate_anOlderDesign_answersWhatItsUpgradeChanged(ApiClient client) {
		JsonNode validation = client.post("/validate", Json.object("document", PRICED_AT_ZERO)).json();

		assertThat(validation.get("upgrades")).isEqualTo(CHANGES);
	}

	@Test
	void importDesign_ofACurrentDesign_answersNoUpgrades(ApiClient client) {
		JsonNode imported = client.post("/projects/import", Examples.starter()).json();

		assertThat(imported.has("upgrades")).isFalse();
	}

}
