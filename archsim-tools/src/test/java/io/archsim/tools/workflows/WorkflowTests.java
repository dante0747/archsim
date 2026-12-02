package io.archsim.tools.workflows;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A workflow's step as the tests take it: the shell it names itself, its script and its
 * {@code env} as the workflow writes them.
 */
class WorkflowTests {

	@Test
	void step_aStepThatSaysShellBash_hasThatShellItsScriptAndItsVariables() {
		WorkflowStep step = workflow("shell: bash").step("build", "Check");

		assertThat(step).isEqualTo(
				new WorkflowStep("bash", "test \"$ANSWER\" = yes", Map.of("ANSWER", "${{ inputs.answer }}"), Map.of()));
	}

	@Test
	void step_aStepThatNamesNoShell_hasNone() {
		assertThat(workflow("").step("build", "Check").shell()).isEmpty();
	}

	private static Workflow workflow(String shell) {
		return Workflow.parse("test.yml", """
				jobs:
				  build:
				    steps:
				      - name: Check
				        %s
				        env:
				          ANSWER: ${{ inputs.answer }}
				        run: test "$ANSWER" = yes
				""".formatted(shell));
	}

}
