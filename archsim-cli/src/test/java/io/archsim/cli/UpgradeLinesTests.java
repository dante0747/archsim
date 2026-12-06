package io.archsim.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

import io.archsim.model.document.ArchitectureDocument;
import io.archsim.parity.UpgradeNoteDepartures;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A command that reads a design at an older schema says on standard error what upgrading
 * it changed, a line each (ADR-0139), and prints on standard output what it did before.
 */
class UpgradeLinesTests {

	private static final String RAISED = "note: api.scaleIntervalS: 0.05 s raised to 0.1 s by the upgrade to schema"
			+ " 1.12, the shortest interval a periodic loop may have.\n";

	/** A design's vCPUs pinned to whole cores, as the upgrade to 1.11 pins them. */
	private static final String PINNED = "\"siblingSpeed\": 1, ";

	@TempDir
	private Path folder;

	@Test
	void validate_aDesignSavedBeforeOnePointTwelve_printsWhatItsUpgradeChangedOnStandardError() throws IOException {
		ArchsimRun validated = ArchsimRun.of("validate", design("1.11", PINNED, "0.05").toString());

		assertThat(validated.err()).isEqualTo(RAISED);
		assertThat(validated.out()).isEqualTo("VALID\n");
	}

	@Test
	void validate_aCurrentDesign_printsNothingOnStandardError() throws IOException {
		ArchsimRun validated = ArchsimRun.of("validate",
				design(ArchitectureDocument.SCHEMA_VERSION, PINNED, "0.1").toString());

		assertThat(validated.err()).isEmpty();
	}

	@Test
	void analyze_aDesignSavedBeforeOnePointTwelve_printsWhatItsUpgradeChangedOnStandardError() throws IOException {
		ArchsimRun analyzed = ArchsimRun.of("analyze", design("1.11", PINNED, "0.05").toString());

		assertThat(analyzed.err()).isEqualTo(RAISED);
	}

	@Test
	void run_aDesignSavedBeforeOnePointEleven_saysItsVcpusArePinnedToWholeCores() throws IOException {
		ArchsimRun ran = ArchsimRun.of("run", design("1.10", "", "0.5").toString());

		assertThat(ran.err()).startsWith("note: siblingSpeed: set to 1 for the design by the upgrade to schema 1.11");
	}

	// every command that reads a design says what upgrading it changed before anything
	// else on standard error: one recorded case of each, its design at an older schema
	@ParameterizedTest(name = "{0}")
	@ValueSource(strings = { "validate", "run", "analyze", "check", "compare", "export", "calibrate" })
	void command_aRecordedDesignAtAnOlderSchema_printsWhatItsUpgradeChangedFirst(String command) throws IOException {
		JsonNode recorded = RecordedCases.of(command)
			.stream()
			.filter((recordedCase) -> recordedCase.has("design") && !recordedCase.has("crash")
					&& !recordedCase.has("usage") && !recordedCase.path("args").toString().contains("{url}"))
			.filter((recordedCase) -> !UpgradeNoteDepartures.of(recordedCase.get("design")).isEmpty())
			.findFirst()
			.orElseThrow();
		StringBuilder notes = new StringBuilder();
		UpgradeNoteDepartures.of(recorded.get("design"))
			.forEach((note) -> notes.append("note: ").append(note.message()).append('\n'));

		String printed = RecordedCases.run(recorded, this.folder).err();

		assertThat(printed).startsWith(notes.toString());
	}

	/**
	 * Writes clients calling a service that autoscales.
	 * @param version the design's schema version
	 * @param architecture more of its architecture's settings, each followed by a comma
	 * @param scaleIntervalS how often its autoscaler evaluates, in seconds, as JSON
	 * @return the file
	 */
	private Path design(String version, String architecture, String scaleIntervalS) throws IOException {
		Path design = this.folder.resolve("upgraded.json");
		Files.writeString(design, """
				{"schemaVersion": "%s", "kind": "archsim.architecture", "metadata": {"name": "upgraded"},
				 "architecture": {%s"nodes": [{"id": "clients", "type": "traffic_source"},
				    {"id": "api", "type": "service", "config": {"autoscaling": true, "scaleIntervalS": %s}}],
				  "edges": [{"id": "clients-api", "source": "clients", "target": "api"}]},
				 "workload": {"rps": 50, "durationS": 5, "warmupS": 1}}""".formatted(version, architecture,
				scaleIntervalS));
		return design;
	}

}
