package io.archsim.parity;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.upgrade.UpgradeChange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * The Java's notes on what upgrading a recorded design changed, taken out as the frozen
 * engine never wrote them (ADR-0139): exactly the notes the design's upgrade gives, where
 * the Java puts them. A report or an answer missing one, or with one out of place, fails.
 */
class UpgradeNoteDeparturesTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** A design at the frozen engine's schema, with a third-party API priced at 0. */
	private static final JsonNode DESIGN = JSON.readTree("""
			{"schemaVersion": "1.7", "architecture": {"nodes": [
			 {"id": "mail", "type": "external_api", "config": {"costPerMillionRequests": 0}}], "edges": []}}""");

	private static final String UNSET = UpgradeNoteDepartures.of(DESIGN).getFirst().message();

	private static final String PINNED = UpgradeNoteDepartures.of(DESIGN).getLast().message();

	@Test
	void of_aDesignAtTheFrozenSchema_isItsApiPriceUnsetAndItsWholeCores() {
		assertThat(UpgradeNoteDepartures.of(DESIGN)).extracting(UpgradeChange::setting)
			.containsExactly("costPerMillionRequests", "siblingSpeed");
	}

	@Test
	void of_aDesignThatCannotBeUpgraded_isNone() {
		assertThat(UpgradeNoteDepartures.of(JSON.readTree("{\"schemaVersion\": \"0.9\"}"))).isEmpty();
	}

	@Test
	void reportAsRecorded_modelNotesEndingWithTheUpgrades_endBeforeThem() {
		JsonNode report = report("Not modeled: GC pauses.", UNSET, PINNED);

		assertThat(UpgradeNoteDepartures.reportAsRecorded(report, DESIGN)).isEqualTo(report("Not modeled: GC pauses."));
	}

	@Test
	void reportAsRecorded_modelNotesMissingAnUpgrade_fails() {
		JsonNode report = report("Not modeled: GC pauses.", PINNED);

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> UpgradeNoteDepartures.reportAsRecorded(report, DESIGN));
	}

	@Test
	void reportAsRecorded_modelNotesWithoutAnyUpgrade_fails() {
		JsonNode report = report("Not modeled: GC pauses.");

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> UpgradeNoteDepartures.reportAsRecorded(report, DESIGN));
	}

	@Test
	void reportAsRecorded_upgradesBeforeAnotherNote_fails() {
		JsonNode report = report(UNSET, PINNED, "Not modeled: GC pauses.");

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> UpgradeNoteDepartures.reportAsRecorded(report, DESIGN));
	}

	@Test
	void reportAsRecorded_aDesignWhoseUpgradeChangesNothing_isTheReportAsItIs() {
		JsonNode current = JSON.readTree("{\"schemaVersion\": \"1.12\"}");
		JsonNode report = report("Not modeled: GC pauses.");

		assertThat(UpgradeNoteDepartures.reportAsRecorded(report, current)).isEqualTo(report);
	}

	@Test
	void errorAsRecorded_textStartingWithTheUpgrades_isTheTextAfterThem() {
		String printed = "note: " + UNSET + "\nnote: " + PINNED + "\nCannot simulate: document is invalid\n";

		assertThat(UpgradeNoteDepartures.errorAsRecorded(printed, DESIGN))
			.isEqualTo("Cannot simulate: document is invalid\n");
	}

	@Test
	void errorAsRecorded_textOfACommandThatRefusedBeforeReadingTheDesign_isLeftAsItIs() {
		String printed = "Cannot calibrate: the mapping is not YAML\n";

		assertThat(UpgradeNoteDepartures.errorAsRecorded(printed, DESIGN)).isEqualTo(printed);
	}

	@Test
	void answerAsRecorded_anAnswerWithTheUpgrades_isTheAnswerWithoutThem() {
		ObjectNode answer = JSON.createObjectNode().put("valid", true);
		answer.putArray("upgrades")
			.add(UpgradeNoteDepartures.of(DESIGN).getFirst().toJson())
			.add(UpgradeNoteDepartures.of(DESIGN).getLast().toJson());

		assertThat(UpgradeNoteDepartures.answerAsRecorded(answer, DESIGN))
			.isEqualTo(JSON.createObjectNode().put("valid", true));
	}

	@Test
	void answerAsRecorded_anAnswerWithOtherUpgrades_fails() {
		ObjectNode answer = JSON.createObjectNode().put("valid", true);
		answer.putArray("upgrades").add(UpgradeNoteDepartures.of(DESIGN).getLast().toJson());

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> UpgradeNoteDepartures.answerAsRecorded(answer, DESIGN));
	}

	@Test
	void answerAsRecorded_anAnswerWithoutUpgrades_fails() {
		ObjectNode answer = JSON.createObjectNode().put("valid", true);

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> UpgradeNoteDepartures.answerAsRecorded(answer, DESIGN));
	}

	private static JsonNode report(String... notes) {
		ObjectNode report = JSON.createObjectNode();
		ArrayNode modelNotes = report.putObject("assumptions").putArray("modelNotes");
		for (String note : notes) {
			modelNotes.add(note);
		}
		return report;
	}

}
