package io.archsim.benchmarks;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import org.jspecify.annotations.Nullable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;

import io.archsim.benchmarks.campaign.Campaign;
import io.archsim.benchmarks.experiments.Experiment;
import io.archsim.benchmarks.experiments.Experiments;

/**
 * A stack's command ({@code postgres}, {@code cache}, ...) or {@code all}: each of its
 * experiments calibrated, predicted, measured and compared on Docker. A held-out
 * experiment runs only on a frozen engine with nothing uncommitted; otherwise the command
 * leaves it out, saying why, and stops before any stack starts when that leaves nothing
 * to run.
 */
@Command(
		description = "calibrate, predict, measure and compare the stack's experiments on Docker (held-out "
				+ "experiments only with a frozen engine)",
		mixinStandardHelpOptions = true, version = Benchmarks.VERSION)
final class StackCommand implements Callable<Integer>, HarnessRules.JavaEngineOnly {

	@Spec
	private CommandSpec spec = CommandSpec.create();

	@Option(names = "--only", paramLabel = "EXPERIMENT", description = "run one experiment of the stack")
	private @Nullable String only;

	@Option(names = "--archive",
			description = "first move each experiment's latest results into its next run-N/ (kept history)")
	private boolean archive;

	@Option(names = "--runs", defaultValue = "1",
			description = "independent runs of each experiment, each on a fresh stack, rotating through the "
					+ "experiments; with more than one, every run first archives the one before")
	private int runs;

	@Option(names = "--keep", description = "leave the stack running afterwards")
	private boolean keep;

	private final HarnessSetup setup;

	private final @Nullable String stack;

	private StackCommand(HarnessSetup setup, @Nullable String stack) {
		this.setup = setup;
		this.stack = stack;
	}

	/**
	 * A stack's command.
	 * @param setup what the command works with
	 * @param stack the stack
	 * @return the command
	 */
	static StackCommand of(HarnessSetup setup, String stack) {
		return new StackCommand(setup, stack);
	}

	/**
	 * {@code all}: every stack's.
	 * @param setup what the command works with
	 * @return the command
	 */
	static StackCommand all(HarnessSetup setup) {
		return new StackCommand(setup, null);
	}

	@Override
	public Integer call() {
		if (this.runs < 1) {
			throw new ParameterException(this.spec.commandLine(), "--runs: at least 1, not " + this.runs);
		}
		List<String> names = experiments();
		if (this.only != null && !names.contains(this.only)) {
			String onStack = (this.stack != null) ? " on " + this.stack : "";
			throw new ParameterException(this.spec.commandLine(), "--only: no experiment '" + this.only + "'" + onStack
					+ " (one of " + String.join(", ", names) + ")");
		}
		Campaign campaign = DockerCampaign.of(this.setup);
		Map<String, List<String>> plan = (this.stack != null) ? campaign.plan(List.of(this.stack), this.only)
				: campaign.planAll(this.only);
		campaign.run(plan, new Campaign.Options(this.archive, this.runs, this.keep));
		return 0;
	}

	// the experiments --only may name: the stack's, or every stack's for all
	private List<String> experiments() {
		if (this.stack != null) {
			return Experiments.standard().stacks().getOrDefault(this.stack, List.of());
		}
		return Experiments.standard().all().stream().map(Experiment::id).toList();
	}

}
