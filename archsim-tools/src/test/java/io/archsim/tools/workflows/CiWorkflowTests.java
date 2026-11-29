package io.archsim.tools.workflows;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The CI workflow as the repository has it (ADR-0122): its "CI result" job, the check to
 * require, needs every other job and runs whatever they did, and its check passes only
 * when the commit messages and the changed parts passed and every other job passed or
 * skipped because the change did not need it. The check runs in bash on a Linux runner,
 * and so do the tests that run it.
 */
class CiWorkflowTests {

	private static final String RESULT_JOB = "result";

	private static final String RESULT_CHECK = "Check that every job passed or was not needed";

	@Test
	void resultJob_always_needsEveryOtherJob() throws IOException {
		Set<String> others = new HashSet<>(Workflow.read("ci.yml").jobIds());
		others.remove(RESULT_JOB);

		assertThat(resultJob().get("needs")).asInstanceOf(InstanceOfAssertFactories.LIST)
			.containsExactlyInAnyOrderElementsOf(others);
	}

	// with !cancelled(), a cancelled run would skip it, and a required check counts a
	// skipped job as passed
	@Test
	void resultJob_aJobThatFailedOrWasCancelled_stillRuns() throws IOException {
		assertThat(resultJob().get("if")).isEqualTo("always()");
	}

	@Test
	void resultJob_name_isTheCheckToRequire() throws IOException {
		assertThat(resultJob().get("name")).isEqualTo("CI result");
	}

	// so GitHub runs it with pipefail, as the tests do
	@Test
	void resultCheck_shell_isBash() throws IOException {
		assertThat(resultCheck().shell()).isEqualTo("bash");
	}

	// the tests give the check these variables' values, so a change to them shows here
	@Test
	void resultCheck_env_readsEachResultFromTheNeedsContext() throws IOException {
		assertThat(resultCheck().env()).isEqualTo(Map.of("COMMITS", "${{ needs.commits.result }}", "CHANGES",
				"${{ needs.changes.result }}", "RESULTS", "${{ join(needs.*.result, ' ') }}"));
	}

	@EnabledOnOs(OS.LINUX)
	@ParameterizedTest
	@ValueSource(strings = { "success success success success success success success",
			"success success skipped skipped skipped skipped success" })
	void resultCheck_everyJobPassedOrWasNotNeeded_passes(String results, @TempDir Path folder) throws Exception {
		WorkflowStep.Run run = runResultCheck(folder, "success", "success", results);

		assertThat(run.exitCode()).as(run.log()).isZero();
	}

	@EnabledOnOs(OS.LINUX)
	@ParameterizedTest
	@ValueSource(strings = { "success success failure skipped skipped skipped success",
			"success success cancelled skipped skipped skipped success" })
	void resultCheck_aJobThatFailedOrWasCancelled_fails(String results, @TempDir Path folder) throws Exception {
		WorkflowStep.Run run = runResultCheck(folder, "success", "success", results);

		assertThat(run.exitCode()).isOne();
		assertThat(run.log()).contains("::error::a job did not pass");
	}

	// the changed parts' failure skips every job they gate, and a skipped job passes; so
	// does a skipped changed parts, which only this check catches
	@EnabledOnOs(OS.LINUX)
	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			success | failure | success failure skipped skipped skipped skipped skipped
			success | skipped | success skipped skipped skipped skipped skipped skipped
			failure | success | failure success success skipped skipped skipped success
			""")
	void resultCheck_theCommitMessagesOrTheChangedPartsDidNotPass_fails(String commits, String changes, String results,
			@TempDir Path folder) throws Exception {
		WorkflowStep.Run run = runResultCheck(folder, commits, changes, results);

		assertThat(run.exitCode()).isOne();
		assertThat(run.log()).contains(
				"::error::the commit messages (" + commits + ") or the changed parts (" + changes + ") did not pass");
	}

	@EnabledOnOs(OS.LINUX)
	@Test
	void resultCheck_aResultItDoesNotKnow_fails(@TempDir Path folder) throws Exception {
		WorkflowStep.Run run = runResultCheck(folder, "success", "success",
				"success success neutral skipped skipped skipped success");

		assertThat(run.exitCode()).isOne();
	}

	// so that a slip in the expression that gives them cannot turn the check off
	@EnabledOnOs(OS.LINUX)
	@ParameterizedTest
	@ValueSource(strings = { "", "   " })
	void resultCheck_noJobResults_fails(String results, @TempDir Path folder) throws Exception {
		WorkflowStep.Run run = runResultCheck(folder, "success", "success", results);

		assertThat(run.exitCode()).isOne();
		assertThat(run.log()).contains("::error::no job results to check");
	}

	private static Map<?, ?> resultJob() throws IOException {
		return Workflow.read("ci.yml").job(RESULT_JOB);
	}

	private static WorkflowStep resultCheck() throws IOException {
		return Workflow.read("ci.yml").step(RESULT_JOB, RESULT_CHECK);
	}

	// the result job's check, given what its env reads from the needs context
	private static WorkflowStep.Run runResultCheck(Path folder, String commits, String changes, String results)
			throws IOException, InterruptedException {
		return resultCheck().run(folder, Map.of("COMMITS", commits, "CHANGES", changes, "RESULTS", results));
	}

}
