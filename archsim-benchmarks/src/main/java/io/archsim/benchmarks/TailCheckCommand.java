package io.archsim.benchmarks;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

import io.archsim.benchmarks.experiments.Experiments;
import io.archsim.benchmarks.machine.TailCheck;

/**
 * {@code tail-check}: what sets an experiment's tail near its knee, measured with every
 * instrument on its stack and against the latency the testbed and the service's HTTP
 * stack add (the echo ladder), and written to {@code results/investigations/}.
 */
@Command(name = "tail-check",
		description = "measure an experiment's stack at shares of its latest measured knee with every instrument, "
				+ "then the echo ladder on its health endpoint (writes results/investigations/; Docker, about "
				+ "12 minutes for five shares)",
		mixinStandardHelpOptions = true, version = Benchmarks.VERSION)
final class TailCheckCommand implements Callable<Integer>, HarnessRules.JavaEngineOnly {

	@Spec
	private CommandSpec spec = CommandSpec.create();

	@Parameters(paramLabel = "EXPERIMENT",
			description = "the experiment; a held-out one only once its campaign has measured it")
	private String experiment = "";

	@Option(names = "--fractions", split = ",", paramLabel = "SHARE",
			description = "the shares of the latest measured knee to measure at, each giving at least 1 req/s "
					+ "(default: ${DEFAULT-VALUE})")
	private List<Double> fractions = new ArrayList<>(TailCheck.FRACTIONS);

	@Option(names = "--no-breakdown",
			description = "measure as a campaign does, without k6's breakdown of each request's time and its cost "
					+ "to k6's CPU")
	private boolean noBreakdown;

	private final HarnessSetup setup;

	TailCheckCommand(HarnessSetup setup) {
		this.setup = setup;
	}

	/**
	 * Measures the experiment, or refuses it before Docker starts.
	 * @return 0
	 * @throws ParameterException for an unknown experiment, one with no comparison (a
	 * held-out one stays sealed until its campaign has measured it), one whose latest
	 * comparison has no measured knee, or shares that give no load
	 */
	@Override
	public Integer call() {
		Path results = this.setup.layout().results();
		TailCheck.Plan plan;
		try {
			plan = TailCheck.plan(results, Experiments.standard().get(this.experiment), this.fractions);
		}
		catch (IllegalArgumentException ex) {
			throw new ParameterException(this.spec.commandLine(), ex.getMessage(), ex);
		}
		Path written = TailCheck.onDocker(this.setup.checkTools())
			.run(results, this.noBreakdown ? plan.withoutBreakdown() : plan, this.setup.provenance().of());
		this.setup.log().line("wrote " + this.setup.layout().name(written));
		return 0;
	}

}
