package io.archsim.tools.workflows;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * A workflow's step, which runs as GitHub runs a step that says {@code shell: bash} on a
 * Linux runner: from a file, by {@code bash --noprofile --norc -eo pipefail}. A case
 * gives it the values of the variables it reads, its {@code env}'s as GitHub would work
 * them out and the runner's, and stand-ins for the commands it calls: scripts of the
 * case's own, first on {@code PATH}, that record what they were asked and answer as the
 * case asks.
 *
 * @param shell the shell the step names itself, or none ({@code ""})
 * @param script its script, its {@code run}
 * @param env the variables its {@code env} sets, as the workflow writes them
 * @param standIns each stand-in's script, by the command it stands in for
 */
public record WorkflowStep(String shell, String script, Map<String, String> env, Map<String, String> standIns) {

	private static final int TIMEOUT_SECONDS = 60;

	/**
	 * A step with the variables and stand-ins given.
	 * @param shell the shell the step names itself, or none ({@code ""})
	 * @param script its script, its {@code run}
	 * @param env the variables its {@code env} sets, as the workflow writes them
	 * @param standIns each stand-in's script, by the command it stands in for
	 */
	public WorkflowStep {
		env = Map.copyOf(env);
		standIns = Map.copyOf(standIns);
	}

	/**
	 * This step with a stand-in for a command it calls.
	 * @param command the command
	 * @param standIn the stand-in's script
	 * @return the step
	 */
	public WorkflowStep withStandIn(String command, String standIn) {
		Map<String, String> withIt = new HashMap<>(this.standIns);
		withIt.put(command, standIn);
		return new WorkflowStep(this.shell, this.script, this.env, withIt);
	}

	/**
	 * Runs the step.
	 * @param folder a folder of the case's own, where the step runs and its files go
	 * @param environment the values of the variables the step reads
	 * @return its exit code and what it printed
	 * @throws IllegalStateException when the step does not say {@code shell: bash}:
	 * GitHub runs a step that names no shell with {@code bash -e}, without pipefail, not
	 * as this runs it
	 * @throws IOException when its files cannot be written or read
	 * @throws InterruptedException when interrupted while it runs
	 */
	public Run run(Path folder, Map<String, String> environment) throws IOException, InterruptedException {
		if (!"bash".equals(this.shell)) {
			throw new IllegalStateException("a step that does not say shell: bash (its shell: '" + this.shell
					+ "'), which GitHub would not run as the tests do");
		}
		Path bin = Files.createDirectories(folder.resolve("bin"));
		for (Map.Entry<String, String> standIn : this.standIns.entrySet()) {
			Path command = Files.writeString(bin.resolve(standIn.getKey()), standIn.getValue(), StandardCharsets.UTF_8);
			command.toFile().setExecutable(true);
		}
		// from a file, as GitHub runs a step that says shell: bash:
		// bash --noprofile --norc -eo pipefail {0}
		Path file = Files.writeString(folder.resolve("step.sh"), this.script, StandardCharsets.UTF_8);
		// its output goes to a file, so the deadline holds while it is silent
		Path printed = folder.resolve("log");
		ProcessBuilder bash = new ProcessBuilder("bash", "--noprofile", "--norc", "-eo", "pipefail", file.toString())
			.directory(folder.toFile())
			.redirectErrorStream(true)
			.redirectOutput(printed.toFile());
		bash.environment().putAll(environment);
		bash.environment().put("PATH", bin + File.pathSeparator + System.getenv("PATH"));
		Process process = bash.start();
		boolean ended = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		String log = Files.readString(printed, StandardCharsets.UTF_8);
		if (!ended) {
			process.destroyForcibly();
			throw new IllegalStateException("the step ran past " + TIMEOUT_SECONDS + " s:\n" + log);
		}
		return new Run(process.exitValue(), log);
	}

	/**
	 * What a run of a step did.
	 *
	 * @param exitCode the step's exit code
	 * @param log what it printed
	 */
	public record Run(int exitCode, String log) {
	}

}
