package io.archsim.app.projects;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.model.upgrade.UpgradeChange;
import io.archsim.model.upgrade.Upgrades;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A project made or saved from a design at an older schema answers with what upgrading
 * the design changed, {@code upgrades} (ADR-0139); one that changed nothing, and a
 * project read, answer without it.
 */
class ProjectUpgradesTests extends ProjectTestSupport {

	/** A design of schema 1.8 with a third-party API priced at 0. */
	private static final String PRICED_AT_ZERO = """
			{"schemaVersion": "1.8", "kind": "archsim.architecture", "metadata": {"name": "Old"},
			 "architecture": {"nodes": [
			  {"id": "mail", "type": "external_api", "config": {"costPerMillionRequests": 0}}], "edges": []}}""";

	@Test
	void importDesign_aDesignSavedBeforeOnePointNine_answersWhatItsUpgradeChanged() {
		JsonNode project = created(post("/api/v1/projects/import", PRICED_AT_ZERO));

		assertThat(project.path("upgrades").valueStream().map((note) -> note.path("setting").asString()))
			.containsExactly("costPerMillionRequests", "siblingSpeed");
		assertThat(project.at("/upgrades/0/nodeId").asString()).isEqualTo("mail");
		assertThat(project.at("/upgrades/0/message").asString())
			.startsWith("mail.costPerMillionRequests: 0 left unset by the upgrade to schema 1.9");
	}

	@Test
	void importDesign_aDesignSavedBeforeOnePointNine_answersEachChangeAsTheModelWritesIt() {
		JsonNode project = created(post("/api/v1/projects/import", PRICED_AT_ZERO));

		assertThat(project.get("upgrades"))
			.isEqualTo(UpgradeChange.toJson(Upgrades.toCurrent(JSON.readTree(PRICED_AT_ZERO)).changes()));
	}

	@Test
	void create_aDocumentSavedBeforeOnePointNine_answersWhatItsUpgradeChanged() {
		JsonNode project = created(post("/api/v1/projects", "{\"document\": " + PRICED_AT_ZERO + "}"));

		assertThat(project.path("upgrades").size()).isEqualTo(2);
	}

	@Test
	void update_aDocumentSavedBeforeOnePointNine_answersWhatItsUpgradeChanged() {
		String id = created(post("/api/v1/projects", "{}")).path("id").asString();

		JsonNode saved = json(put("/api/v1/projects/" + id, "{\"document\": " + PRICED_AT_ZERO + "}"));

		assertThat(saved.path("upgrades").size()).isEqualTo(2);
	}

	@Test
	void create_withoutADocument_answersNoUpgrades() {
		JsonNode project = created(post("/api/v1/projects", "{}"));

		assertThat(project.has("upgrades")).isFalse();
	}

	@Test
	void get_aProjectMadeFromAnOlderDesign_answersNoUpgrades() {
		String id = created(post("/api/v1/projects/import", PRICED_AT_ZERO)).path("id").asString();

		JsonNode fetched = json(mvc().get().uri("/api/v1/projects/" + id).exchange());

		assertThat(fetched.has("upgrades")).isFalse();
	}

}
