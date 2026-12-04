package io.archsim.benchmarks.machine;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiFunction;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.calibration.Settling;
import io.archsim.benchmarks.campaign.MachineEnvironment;
import io.archsim.benchmarks.campaign.Measurement;
import io.archsim.benchmarks.docker.Instruments;
import io.archsim.benchmarks.docker.StackLifecycle;
import io.archsim.benchmarks.experiments.Experiment;
import io.archsim.benchmarks.experiments.Protocol;
import io.archsim.benchmarks.load.K6;
import io.archsim.benchmarks.load.K6Measured;
import io.archsim.benchmarks.load.Traffic;
import io.archsim.benchmarks.results.ResultFiles;
import io.archsim.benchmarks.results.Timestamps;

/**
 * What sets an experiment's tail near its knee (the accuracy programme's P3). Its stack
 * is started and settled. Steps at shares of its latest measured knee are measured as a
 * campaign measures them, with every instrument a repeat records (k6's own CPU pressure,
 * each container's CPU pressure, the service's own timings and its garbage-collection
 * pauses) and, unless the plan leaves it out as a campaign does, k6's breakdown of each
 * request's time, which costs k6 some of its CPU (ADR-0127). Then the echo ladder runs at
 * the same loads: k6 against the service's health endpoint, which does no work, for the
 * latency the testbed and the service's HTTP stack add without any handler work. It
 * writes {@code results/investigations/<start>-<experiment>-tail.json}. A held-out
 * experiment is refused until its campaign, which a frozen engine predicts first, has
 * measured it; after that nothing of it is unseen.
 */
public final class TailCheck {

	/** The shares of the measured knee measured at, by default. */
	public static final List<Double> FRACTIONS = List.of(0.5, 0.75, 0.9, 1.0, 1.1);

	/** The echo ladder's traffic: the health endpoint alone. */
	private static final String ECHO = "health:1";

	private static final String HOW = "The experiment's stack, settled, measured at shares of its latest "
			+ "measured knee as a campaign measures a step (" + Measurement.REPEATS + " repeats of k6's "
			+ Protocol.WARMUP_S + " s warm-up and " + Protocol.DURATION_S + " s window), each repeat with k6's "
			+ "own CPU pressure, each container's CPU pressure, the service's own timings and garbage-collection "
			+ "pauses, which count from the repeat's reset and so span the warm-up too, and, where breakdown is true, "
			+ "k6's breakdown of a request's time, which a campaign leaves out for its cost to k6's CPU; then the "
			+ "echo ladder: k6 against the service's health endpoint, which does no work, "
			+ "at the same loads, once each, for the latency the testbed and the service's HTTP stack add without "
			+ "any handler work.";

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private final CheckTools tools;

	private final BiFunction<Instruments, K6, Steps> stepsOn;

	/**
	 * A check on a machine's Docker.
	 * @param tools what the machine's checks work with
	 * @param stepsOn the measured steps on a running stack, given its instruments and k6:
	 * a campaign's {@link Measurement} ({@link #onDocker}), or a test's
	 */
	TailCheck(CheckTools tools, BiFunction<Instruments, K6, Steps> stepsOn) {
		this.tools = tools;
		this.stepsOn = stepsOn;
	}

	/**
	 * The check with a campaign's measurement of each step.
	 * @param tools what the machine's checks work with
	 * @return the check
	 */
	public static TailCheck onDocker(CheckTools tools) {
		return new TailCheck(tools,
				(running, k6) -> new Measurement(running, k6, Measurement.OWN_THREADS, tools.log())::step);
	}

	/**
	 * What a check of an experiment measures, refused before any work when it cannot be
	 * measured.
	 * @param results the results folder, where the experiment's latest comparison is
	 * @param experiment the experiment
	 * @param fractions the shares of its measured knee to measure at
	 * @return the plan
	 * @throws IllegalArgumentException for an experiment with no comparison (a held-out
	 * one stays sealed until its campaign has measured it), one whose latest comparison
	 * has no measured knee, or shares that give no load
	 */
	public static Plan plan(Path results, Experiment experiment, List<Double> fractions) {
		JsonNode comparison = ResultFiles.read(results.resolve(experiment.id()).resolve("comparison.json"))
			.orElseThrow(() -> new IllegalArgumentException(unmeasured(experiment)));
		return new Plan(experiment, measuredKnee(comparison, experiment), fractions, true);
	}

	/**
	 * Measures an experiment near its knee.
	 * @param results the results folder, where the check is written
	 * @param plan what to measure
	 * @param provenance what measures it: the commit, the trees, the build and the
	 * machine ({@link io.archsim.benchmarks.provenance.Provenance})
	 * @return the file written
	 */
	public Path run(Path results, Plan plan, JsonNode provenance) {
		Experiment experiment = plan.experiment();
		String started = Timestamps.now(this.tools.log().clock());
		StackLifecycle stacks = this.tools.stacks();
		Instruments running = stacks.up(experiment.stack());
		ObjectNode measured;
		try {
			K6 k6 = k6(running, plan);
			Settling.settle(running, k6, this.tools.log(), experiment);
			measured = measure(this.stepsOn.apply(running, k6), k6, plan);
		}
		finally {
			stacks.down(experiment.stack());
		}
		ObjectNode file = NODES.objectNode()
			.put("experiment", experiment.id())
			.put("at", started)
			.put("how", HOW)
			.put("breakdown", plan.breakdown());
		ArrayNode shares = file.putObject("knee").put("measuredRps", plan.kneeRps()).putArray("fractions");
		plan.fractions().forEach(shares::add);
		file.set("provenance", provenance);
		file.set("environment", recorded(experiment));
		file.setAll(measured);
		Path path = results.resolve("investigations")
			.resolve(started.replace(':', '-') + "-" + experiment.id() + "-tail.json");
		ResultFiles.write(path, file);
		return path;
	}

	// the machine's environment with the experiment's own image and the cpusets its
	// stack was started with, as a campaign's environment.json records them
	private ObjectNode recorded(Experiment experiment) {
		ObjectNode environment = this.tools.machine().get().deepCopy();
		environment.withObjectProperty("images").put("service", MachineEnvironment.image(experiment));
		ObjectNode pinned = environment.putObject("cpusets");
		this.tools.cpusets().of(experiment.stack(), this.tools.environment()).forEach(pinned::put);
		return environment;
	}

	// k6 on the running stack, asked for the breakdown when the plan wants it
	private K6 k6(Instruments running, Plan plan) {
		K6 k6 = new K6(running.compose(), this.tools.summaries());
		return plan.breakdown() ? k6.withBreakdown() : k6;
	}

	private ObjectNode measure(Steps steps, K6 k6, Plan plan) {
		Experiment experiment = plan.experiment();
		ArrayNode ladder = NODES.arrayNode();
		for (long rps : plan.rates()) {
			this.tools.log().line("tail-check " + experiment.id() + ": " + rps + " req/s");
			ladder.add(steps.step(experiment, rps));
		}
		ArrayNode echo = NODES.arrayNode();
		for (long rps : plan.rates()) {
			this.tools.log().line("tail-check " + experiment.id() + ": echo at " + rps + " req/s");
			echo.add(echo(k6, experiment, rps));
		}
		ObjectNode check = NODES.objectNode();
		check.set("steps", ladder);
		return check.set("echo", echo);
	}

	// k6 against the health endpoint at a load: the latency the testbed and the service's
	// HTTP stack add without any handler work. It records no k6 CPU: k6's watch dates the
	// load from the service's count of requests, which the health endpoint leaves alone.
	// k6 does about the same work per request either way, so the step at the same load
	// shows its CPU
	private static ObjectNode echo(K6 k6, Experiment experiment, long rps) {
		JsonNode summary = k6.run(Traffic.of(experiment, ECHO, (double) rps),
				new K6.Window(Protocol.WARMUP_S, Protocol.DURATION_S), "echo-" + experiment.id() + "-" + rps);
		return NODES.objectNode().put("offeredRps", rps).setAll(K6Measured.of(summary, Protocol.DURATION_S));
	}

	// why an experiment with no comparison is refused: a held-out one stays sealed until
	// its campaign, on a frozen engine, has measured it
	private static String unmeasured(Experiment experiment) {
		if (experiment.isHeldOut()) {
			return experiment.id() + " is held out and has no comparison: it stays sealed until its campaign, "
					+ "on a frozen engine, has measured it";
		}
		return experiment.id() + " has no comparison: run its campaign first";
	}

	// the latest run's measured knee
	private static double measuredKnee(JsonNode comparison, Experiment experiment) {
		JsonNode knee = comparison.at("/measuredKnee/kneeRps");
		if (!knee.isNumber()) {
			throw new IllegalArgumentException(experiment.id() + "'s latest comparison has no measured knee");
		}
		return knee.doubleValue();
	}

	/**
	 * What a check measures: an experiment its campaign has measured ({@link #plan}), its
	 * latest measured knee, and the shares of the knee to measure at, each giving a load
	 * of at least 1 req/s.
	 *
	 * @param experiment the experiment
	 * @param kneeRps its latest measured knee
	 * @param fractions the shares of the knee
	 * @param breakdown whether k6 also records where each request's time went, at a cost
	 * to its own CPU: {@link #plan} asks for it, {@link #withoutBreakdown} does not
	 */
	public record Plan(Experiment experiment, double kneeRps, List<Double> fractions, boolean breakdown) {

		// refuses shares that give no load; copies the shares
		public Plan {
			if (fractions.isEmpty()) {
				throw new IllegalArgumentException("no share of " + experiment.id() + "'s knee to measure at");
			}
			for (double fraction : fractions) {
				if (!Double.isFinite(fraction) || fraction <= 0 || Math.round(fraction * kneeRps) < 1) {
					throw new IllegalArgumentException("each share of " + experiment.id()
							+ "'s knee must give a load of at least 1 req/s, not " + fraction);
				}
			}
			fractions = List.copyOf(fractions);
		}

		/**
		 * The loads measured at.
		 * @return each share of the knee, in requests per second
		 */
		public List<Long> rates() {
			return this.fractions.stream().map((fraction) -> Math.round(fraction * this.kneeRps)).toList();
		}

		/**
		 * The same plan without k6's breakdown, as a campaign measures.
		 * @return the plan
		 */
		public Plan withoutBreakdown() {
			return new Plan(this.experiment, this.kneeRps, this.fractions, false);
		}

	}

	/**
	 * The measured steps on a running stack.
	 */
	@FunctionalInterface
	interface Steps {

		/**
		 * A step at a load.
		 * @param experiment the experiment
		 * @param rps the load
		 * @return the step, as {@code measured.json} holds it
		 */
		ObjectNode step(Experiment experiment, long rps);

	}

}
