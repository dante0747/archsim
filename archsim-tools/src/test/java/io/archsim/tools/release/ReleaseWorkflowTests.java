package io.archsim.tools.release;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.archsim.tools.workflows.Workflow;
import io.archsim.tools.workflows.WorkflowStep;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The release workflow as the repository has it (ADR-0077): it releases only a commit
 * whose push to main CI passed (ADR-0122), checks its tag with {@link CheckRelease}, run
 * from its source as the workflow runs it, and the checkout releases its own version to
 * the registry the workflow pushes to. The CI check runs in bash on a Linux runner, and
 * so do the tests that run it, with a stand-in for {@code gh}.
 */
class ReleaseWorkflowTests {

	private static final Path ROOT = Path.of(System.getProperty("archsim.repoRoot", "..")).toAbsolutePath().normalize();

	private static final Path SOURCE = Path.of("src/main/java/io/archsim/tools/release/CheckRelease.java")
		.toAbsolutePath();

	private static final String CHECK = "java archsim-tools/src/main/java/io/archsim/tools/release/CheckRelease.java"
			+ " --tag \"$GITHUB_REF_NAME\" --registry \"$REGISTRY\" --github-output \"$GITHUB_OUTPUT\"";

	private static final String VERSION_JOB = "version";

	private static final String CI_CHECK = "Check that CI passed on the tagged commit";

	private static final String SHA = "0123456789abcdef0123456789abcdef01234567";

	/** Between the arguments of a call the stand-in records, which no argument holds. */
	private static final String SEPARATOR = "\u001f";

	/**
	 * A stand-in for gh: it records each call, its arguments apart, prints the case's
	 * answer and exits as the case asks.
	 */
	private static final String GH = """
			#!/usr/bin/env bash
			(IFS=$'\\x1f'; printf '%s\\n' "$*") >> "$GH_CALLS"
			printf '%s\\n' "$GH_ANSWER"
			exit "${GH_EXIT:-0}"
			""";

	@Test
	void versionJob_always_checksTheTagWithCheckRelease() throws IOException {
		WorkflowStep step = release().step(VERSION_JOB, "Check that the tag names the checkout's version");

		assertThat(step.script().strip()).isEqualTo(CHECK);
	}

	// to read the checkout and the tagged commit's CI runs, and nothing else
	@Test
	void versionJob_token_readsTheCheckoutAndTheCiRunsOnly() throws IOException {
		assertThat(release().job(VERSION_JOB).get("permissions"))
			.isEqualTo(Map.of("contents", "read", "actions", "read"));
	}

	// so GitHub runs it with pipefail, as the tests do
	@Test
	void ciCheck_shell_isBash() throws IOException {
		assertThat(release().step(VERSION_JOB, CI_CHECK).shell()).isEqualTo("bash");
	}

	// a pull request's run tested its merge, and only the jobs its diff needed
	@EnabledOnOs(OS.LINUX)
	@Test
	void ciCheck_always_asksForASuccessfulRunOfThePushToMainAtTheTaggedCommit(@TempDir Path folder) throws Exception {
		ciCheck(folder, Map.of("GH_ANSWER", "true"));

		assertThat(ghCalls(folder)).containsExactly(List.of("api",
				"repos/o/r/actions/workflows/ci.yml/runs?head_sha=" + SHA + "&event=push&branch=main&status=success",
				"--jq", ".total_count > 0"));
	}

	@EnabledOnOs(OS.LINUX)
	@Test
	void ciCheck_aGreenRun_letsTheReleaseGoOn(@TempDir Path folder) throws Exception {
		WorkflowStep.Run run = ciCheck(folder, Map.of("GH_ANSWER", "true"));

		assertThat(run.exitCode()).as(run.log()).isZero();
	}

	@EnabledOnOs(OS.LINUX)
	@Test
	void ciCheck_noGreenRun_stopsTheRelease(@TempDir Path folder) throws Exception {
		WorkflowStep.Run run = ciCheck(folder, Map.of("GH_ANSWER", "false"));

		assertThat(run.exitCode()).isOne();
		assertThat(run.log()).contains("::error::CI has not passed on " + SHA);
	}

	// only a clear yes lets the release go on
	@EnabledOnOs(OS.LINUX)
	@ParameterizedTest
	@ValueSource(strings = { "", "1", "null" })
	void ciCheck_anAnswerNeitherTrueNorFalse_stopsTheRelease(String answer, @TempDir Path folder) throws Exception {
		assertThat(ciCheck(folder, Map.of("GH_ANSWER", answer)).exitCode()).isOne();
	}

	@EnabledOnOs(OS.LINUX)
	@Test
	void ciCheck_aQueryThatFails_stopsTheRelease(@TempDir Path folder) throws Exception {
		assertThat(ciCheck(folder, Map.of("GH_ANSWER", "true", "GH_EXIT", "1")).exitCode()).isOne();
	}

	@Test
	void checkout_asItIs_releasesItsVersionToTheWorkflowsRegistry() throws IOException {
		StringWriter err = new StringWriter();

		int exitCode = CheckRelease.run(List.of("--tag", "v" + Checkout.gradleVersion(ROOT), "--registry", registry()),
				ROOT, new PrintWriter(new StringWriter()), new PrintWriter(err, true));

		assertThat(exitCode).as(err.toString()).isZero();
	}

	@Test
	void launch_fromItsSource_runsWithTheJdkAlone(@TempDir Path folder) throws IOException, InterruptedException {
		Files.copy(ROOT.resolve("gradle.properties"), folder.resolve("gradle.properties"));
		for (String composeFile : Checkout.COMPOSE_FILES) {
			Files.createDirectories(folder.resolve(composeFile).getParent());
			Files.copy(ROOT.resolve(composeFile), folder.resolve(composeFile));
		}
		Path java = Path.of(System.getProperty("java.home"), "bin", "java");

		Process process = new ProcessBuilder(java.toString(), SOURCE.toString(), "--tag",
				"v" + Checkout.gradleVersion(ROOT), "--registry", registry())
			.directory(folder.toFile())
			.redirectErrorStream(true)
			.redirectOutput(ProcessBuilder.Redirect.DISCARD)
			.start();

		assertThat(process.waitFor()).isZero();
	}

	private static Workflow release() throws IOException {
		return Workflow.read("release.yml");
	}

	// where the workflow pushes the images
	private static String registry() throws IOException {
		return release().env("REGISTRY");
	}

	// the version job's CI check, with a stand-in for gh that answers as the case asks
	private static WorkflowStep.Run ciCheck(Path folder, Map<String, String> answers)
			throws IOException, InterruptedException {
		Map<String, String> environment = new HashMap<>(Map.of("GITHUB_REPOSITORY", "o/r", "GITHUB_SHA", SHA,
				"GH_CALLS", folder.resolve("gh-calls").toString()));
		environment.putAll(answers);
		return release().step(VERSION_JOB, CI_CHECK).withStandIn("gh", GH).run(folder, environment);
	}

	private static List<List<String>> ghCalls(Path folder) throws IOException {
		return Files.readAllLines(folder.resolve("gh-calls"), StandardCharsets.UTF_8)
			.stream()
			.map((line) -> List.of(line.split(SEPARATOR, -1)))
			.toList();
	}

}
