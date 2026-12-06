package io.archsim.benchmarks;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A stack's command: a stack whose every experiment is sealed stops it before Docker
 * starts, saying why, and an experiment not on the stack is refused.
 */
class StackCommandTests {

	// the test's repository freezes no engine: go-mixed stays sealed
	@Test
	void execute_aSealedExperimentsStack_stopsBeforeDockerSayingWhy(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.smoking(root, Map.of(), 200);
		StringWriter err = new StringWriter();

		int exitCode = machine.commandLine(root, new StringWriter(), err).execute("go-mixed");

		assertThat(exitCode).isEqualTo(1);
		assertThat(err.toString()).startsWith("go-mixed is a held-out experiment (registered 2026-10-30");
		assertThat(machine.docker().commands()).isEmpty();
	}

	@Test
	void execute_onlyAnUnknownExperiment_isRefused(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.smoking(root, Map.of(), 200);
		StringWriter err = new StringWriter();

		int exitCode = machine.commandLine(root, new StringWriter(), err).execute("postgres", "--only", "nope");

		assertThat(exitCode).isEqualTo(2);
		assertThat(err.toString()).contains("--only: no experiment 'nope' on postgres (one of pg-mixed, ");
	}

	@Test
	void execute_onlyAnExperimentOfAnotherStack_isRefusedBeforeDocker(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.smoking(root, Map.of(), 200);
		StringWriter err = new StringWriter();

		int exitCode = machine.commandLine(root, new StringWriter(), err).execute("postgres", "--only", "kafka");

		assertThat(exitCode).isEqualTo(2);
		assertThat(err.toString())
			.contains("--only: no experiment 'kafka' on postgres (one of pg-mixed, pg-hot-row, pg-read, pg-bursty)");
		assertThat(machine.docker().commands()).isEmpty();
	}

	@Test
	void execute_allWithOnlyAnUnknownExperiment_isRefused(@TempDir Path root) throws IOException {
		FakeMachine machine = FakeMachine.smoking(root, Map.of(), 200);
		StringWriter err = new StringWriter();

		int exitCode = machine.commandLine(root, new StringWriter(), err).execute("all", "--only", "nope");

		assertThat(exitCode).isEqualTo(2);
		assertThat(err.toString()).contains("--only: no experiment 'nope' (one of pg-mixed, ");
	}

}
