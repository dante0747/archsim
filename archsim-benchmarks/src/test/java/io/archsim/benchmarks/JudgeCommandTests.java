package io.archsim.benchmarks;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import picocli.CommandLine;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code judge} on the committed development checks: the host machine's refit against the
 * cost law before it, ADR-0126's worked example.
 */
class JudgeCommandTests {

	private static final Clock NOON = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC);

	@Test
	void judge_aChangeThatRegresses_exitsWithItsOwnCodeAndSaysWhy() {
		StringWriter out = new StringWriter();

		int exitCode = commandLine(out).execute("judge", "--before", "1.6.0-law", "--after", "1.6.0-law-host-refit",
				"--target", "bottleneck");

		assertThat(exitCode).isEqualTo(JudgeCommand.REGRESSES);
		assertThat(out.toString().lines()).startsWith("[12:00:00] judge: 1.6.0-law-host-refit against 1.6.0-law")
			.contains("[12:00:00] targets: bottleneck");
	}

	// a label against itself: every run a tie, nothing regresses
	@Test
	void judge_noRegression_exitsWithZero() {
		StringWriter out = new StringWriter();

		int exitCode = commandLine(out).execute("judge", "--before", "1.6.0-law", "--after", "1.6.0-law");

		assertThat(exitCode).isZero();
	}

	@Test
	void judge_aLabelWithNoChecks_isRefused() {
		StringWriter out = new StringWriter();

		int exitCode = commandLine(out).execute("judge", "--before", "1.6.0-law", "--after", "9.9.9");

		assertThat(exitCode).isEqualTo(2);
		assertThat(out.toString()).contains("no development checks of '9.9.9'");
	}

	@Test
	void judge_aTargetThatIsNotJudged_isRefused() {
		StringWriter out = new StringWriter();

		int exitCode = commandLine(out).execute("judge", "--before", "1.6.0-law", "--after", "1.6.0-law-host-refit",
				"--target", "latency");

		assertThat(exitCode).isEqualTo(2);
		assertThat(out.toString()).contains("no target 'latency'");
	}

	// the committed checks were written by another build than either label's: refused
	// before any simulation
	@Test
	void judge_theCalibrationOfAnotherBuild_isRefused() {
		StringWriter out = new StringWriter();

		int exitCode = commandLine(out).execute("judge", "--before", "1.6.0-law", "--after", "1.6.0-law-host-refit",
				"--calibration");

		assertThat(exitCode).isEqualTo(2);
		assertThat(out.toString()).contains("--calibration: the committed calibration checks were written by");
	}

	private static CommandLine commandLine(StringWriter out) {
		PrintWriter writer = new PrintWriter(out, true);
		return Benchmarks.commandLine(Setups.onThisMachine(RepositoryLayout.current(), new HarnessLog(writer, NOON)))
			.setOut(writer)
			.setErr(writer);
	}

}
