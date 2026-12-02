package io.archsim.tools.workflows;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * A workflow's step run as GitHub runs a step that says {@code shell: bash}: with
 * pipefail. A step that does not say so, which GitHub runs with {@code bash -e} alone, is
 * refused.
 */
class WorkflowStepTests {

	@EnabledOnOs(OS.LINUX)
	@Test
	void run_aCommandThatFailsAheadOfAPipe_failsTheStep(@TempDir Path folder) throws Exception {
		WorkflowStep step = new WorkflowStep("bash", "false | true", Map.of(), Map.of());

		assertThat(step.run(folder, Map.of()).exitCode()).isOne();
	}

	@Test
	void run_aStepThatDoesNotSayShellBash_isRefused(@TempDir Path folder) {
		WorkflowStep step = new WorkflowStep("", "false | true", Map.of(), Map.of());

		assertThatIllegalStateException().isThrownBy(() -> step.run(folder, Map.of()))
			.withMessage("a step that does not say shell: bash (its shell: ''), which GitHub would not run as the"
					+ " tests do");
	}

}
