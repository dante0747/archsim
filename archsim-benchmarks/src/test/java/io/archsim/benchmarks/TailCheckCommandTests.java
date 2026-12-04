package io.archsim.benchmarks;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.results.ResultFiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code tail-check} on pg-mixed's stack as a test plays it, its latest measured knee at
 * 4,000 req/s: the check it writes, and what it refuses before Docker starts.
 */
class TailCheckCommandTests {

	private static final String WRITTEN = "benchmarks/results/investigations/2026-11-13T12-34-56Z-pg-mixed-tail.json";

	@Test
	void execute_tailCheck_writesTheCheckAndSaysWhere(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.checking(root, Map.of());
		knee(root);
		StringWriter out = new StringWriter();

		int exitCode = machine.commandLine(root, out, new StringWriter()).execute("tail-check", "pg-mixed");

		assertThat(exitCode).isZero();
		assertThat(out.toString().lines()).last().isEqualTo("[12:34:56] wrote " + WRITTEN);
		assertThat(Files.exists(root.resolve(WRITTEN))).isTrue();
	}

	@Test
	void execute_tailCheckWithShares_measuresThoseInsteadOfTheDefaults(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.checking(root, Map.of());
		knee(root);

		machine.commandLine(root, new StringWriter(), new StringWriter())
			.execute("tail-check", "pg-mixed", "--fractions", "0.5");

		JsonNode check = ResultFiles.read(root.resolve(WRITTEN)).orElseThrow();
		assertThat(check.at("/knee/fractions")).isEqualTo(JsonText.read("[0.5]"));
		assertThat(check.at("/steps/0/offeredRps").longValue()).isEqualTo(2000L);
		assertThat(check.get("steps").size()).isOne();
	}

	@Test
	void execute_tailCheck_recordsWhatMeasuredIt(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.checking(root, Map.of("BENCH_MACHINE", "test-rig"));
		knee(root);

		machine.commandLine(root, new StringWriter(), new StringWriter())
			.execute("tail-check", "pg-mixed", "--fractions", "0.5");

		JsonNode check = ResultFiles.read(root.resolve(WRITTEN)).orElseThrow();
		assertThat(check.get("provenance").propertyNames()).containsExactly("commit", "engineSources", "javaBuild",
				"harnessHash", "dirty", "machineId");
		assertThat(check.at("/provenance/machineId").stringValue()).isEqualTo("test-rig");
	}

	// the steps, a campaign's measurement on the fake machine, are what the breakdown is
	// for
	@Test
	void execute_tailCheck_asksEveryStepsK6RunForTheBreakdown(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.checking(root, Map.of());
		knee(root);

		machine.commandLine(root, new StringWriter(), new StringWriter())
			.execute("tail-check", "pg-mixed", "--fractions", "0.5");

		assertThat(machine.docker().commands()).filteredOn((command) -> command.contains("OUT=step-"))
			.hasSize(3)
			.allMatch((command) -> command.contains(" -e BREAKDOWN=1 "));
	}

	@Test
	void execute_tailCheckWithoutTheBreakdown_measuresAsACampaignDoes(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.checking(root, Map.of());
		knee(root);

		machine.commandLine(root, new StringWriter(), new StringWriter())
			.execute("tail-check", "pg-mixed", "--fractions", "0.5", "--no-breakdown");

		assertThat(ResultFiles.read(root.resolve(WRITTEN)).orElseThrow().get("breakdown").booleanValue()).isFalse();
		assertThat(machine.docker().commands()).noneMatch((command) -> command.contains("BREAKDOWN"));
	}

	// the defaults live in TailCheck.FRACTIONS alone
	@Test
	void execute_tailCheckHelp_namesTheDefaultShares(@TempDir Path root) throws IOException {
		StringWriter out = new StringWriter();

		FakeMachine.checking(root, Map.of()).commandLine(root, out, new StringWriter()).execute("tail-check", "--help");

		assertThat(out.toString().replaceAll("\\s+", " ")).contains("(default: [0.5, 0.75, 0.9, 1.0, 1.1])");
	}

	// what a held-out experiment measures stays unseen until its campaign measures it
	@Test
	void execute_aHeldOutExperiment_isRefusedBeforeDockerStarts(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.checking(root, Map.of());
		StringWriter err = new StringWriter();

		int exitCode = machine.commandLine(root, new StringWriter(), err).execute("tail-check", "go-pool");

		assertThat(exitCode).isEqualTo(2);
		assertThat(err.toString()).contains("go-pool is held out and has no comparison");
		assertThat(machine.docker().commands()).isEmpty();
	}

	@Test
	void execute_anUnknownExperiment_isRefusedBeforeDockerStarts(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.checking(root, Map.of());
		StringWriter err = new StringWriter();

		int exitCode = machine.commandLine(root, new StringWriter(), err).execute("tail-check", "pg-nothing");

		assertThat(exitCode).isEqualTo(2);
		assertThat(err.toString()).contains("no experiment 'pg-nothing'");
		assertThat(machine.docker().commands()).isEmpty();
	}

	@Test
	void execute_anExperimentNeverCompared_isRefusedBeforeDockerStarts(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.checking(root, Map.of());
		StringWriter err = new StringWriter();

		int exitCode = machine.commandLine(root, new StringWriter(), err).execute("tail-check", "pg-mixed");

		assertThat(exitCode).isEqualTo(2);
		assertThat(err.toString()).contains("pg-mixed has no comparison: run its campaign first");
		assertThat(machine.docker().commands()).isEmpty();
	}

	@Test
	void execute_aShareThatGivesNoLoad_isRefusedBeforeDockerStarts(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.checking(root, Map.of());
		knee(root);
		StringWriter err = new StringWriter();

		int exitCode = machine.commandLine(root, new StringWriter(), err)
			.execute("tail-check", "pg-mixed", "--fractions", "0.5,0");

		assertThat(exitCode).isEqualTo(2);
		assertThat(err.toString()).contains("each share of pg-mixed's knee must give a load of at least 1 req/s");
		assertThat(machine.docker().commands()).isEmpty();
	}

	// pg-mixed's latest comparison, its measured knee at 4,000 req/s
	private static void knee(Path root) throws IOException {
		ResultFiles.write(root.resolve("benchmarks/results/pg-mixed/comparison.json"),
				JsonText.read("{\"measuredKnee\": {\"kneeRps\": 4000.0, \"bound\": \"interpolated\"}}"));
	}

}
