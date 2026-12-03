package io.archsim.benchmarks.consistency;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.comparison.CoresTolerance;
import io.archsim.benchmarks.designs.Designs;
import io.archsim.benchmarks.designs.Simulations;
import io.archsim.benchmarks.experiments.Experiment;
import io.archsim.benchmarks.experiments.Experiments;
import io.archsim.benchmarks.experiments.Objective;
import io.archsim.benchmarks.experiments.Protocol;
import io.archsim.benchmarks.resimulation.CheckStamp;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.benchmarks.results.ResultFiles;
import io.archsim.benchmarks.values.PythonValues;
import io.archsim.model.text.PythonText;

/**
 * A kept run's model against its own calibration ({@code calibration-check.json},
 * ADR-0125): the model its predictions used, simulated again at each rate of its
 * calibration staircase over a pass's window, against the median of the passes at that
 * rate, and whether the two agree ({@link ConsistencyChecks}). The inputs were derived
 * from those passes, so a model that disagrees with them was wrong before any load step
 * was measured. It reads no measured load step and is computed after the run, by today's
 * engine; nothing in it was sealed before the run.
 */
public final class CalibrationCheck {

	/** The simulated seconds at each rate: a measured step's warm-up, then a pass. */
	public static final Designs.Window WINDOW = new Designs.Window(Protocol.WARMUP_S, Protocol.CALIBRATION_S);

	/** What a check file is. */
	private static final String KIND = "calibration-check";

	/** What the file holds, in its own words. */
	private static final String HOW = "The model this run's predictions used, simulated again at each rate of its "
			+ "calibration staircase over a pass's window, against the median of the passes at that rate: k6's "
			+ "p50, p95 and success rate, and each container's busy cores. No measured load step is used.";

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private final ModelAtRate model;

	private final Supplier<CheckStamp> stamp;

	/**
	 * A check on a model.
	 * @param model the experiment's model at a load
	 * @param stamp the engine's version, what produces the files and the clock that dates
	 * them, read as each file is made
	 */
	CalibrationCheck(ModelAtRate model, Supplier<CheckStamp> stamp) {
		this.model = model;
		this.stamp = stamp;
	}

	/**
	 * A check on the engine in this process, each rate simulated as the predictions
	 * simulated their steps, over {@link #WINDOW}.
	 * @param stamp the engine's version, what produces the files and the clock that dates
	 * them, read as each file is made
	 * @return the check
	 */
	public static CalibrationCheck onTheEngine(Supplier<CheckStamp> stamp) {
		return on(Simulations.onTheEngine(), stamp);
	}

	/**
	 * A check on an engine's simulations, each rate simulated as the predictions
	 * simulated their steps, over {@link #WINDOW}.
	 * @param simulations the engine's simulations, shared with what else runs on them
	 * @param stamp the engine's version, what produces the files and the clock that dates
	 * them, read as each file is made
	 * @return the check
	 */
	public static CalibrationCheck on(Simulations simulations, Supplier<CheckStamp> stamp) {
		return new CalibrationCheck(
				(experiment, inputs, rate) -> simulations.simulate(Designs.design(experiment, inputs, rate, WINDOW)),
				stamp);
	}

	/**
	 * A kept run's check.
	 * @param run the run
	 * @return the file's value; empty for a run without a calibration staircase
	 */
	public Optional<ObjectNode> of(KeptRun run) {
		JsonNode calibration = PythonValues.orNone(ResultFiles.read(run.file(KeptRun.CALIBRATION)));
		if (!PythonText.truthy(calibration)) {
			return Optional.empty();
		}
		return of(Experiments.standard().get(run.experiment()), calibration);
	}

	/**
	 * An experiment's check from its calibration.
	 * @param experiment the experiment
	 * @param calibration its {@code calibration.json}
	 * @return the file's value; empty without a staircase (the first protocols calibrated
	 * in two passes and kept none)
	 */
	public Optional<ObjectNode> of(Experiment experiment, JsonNode calibration) {
		if (!PythonText.truthy(PythonValues.get(calibration, "staircase"))) {
			return Optional.empty();
		}
		List<ObjectNode> rates = CheckedRates.of(this.model, experiment, calibration);
		ObjectNode file = header(experiment, calibration);
		file.putArray("rates").addAll(rates);
		file.set("checks", ConsistencyChecks.of(rates, calibration.path("inputs").path("anchor")));
		return Optional.of(file);
	}

	/**
	 * A check file in one line of a log.
	 * @param file a check file's value
	 * @return whether the model is consistent with its calibration, and what it
	 * contradicts when it is not
	 */
	public static String summary(JsonNode file) {
		return CheckSummary.of(file);
	}

	private ObjectNode header(Experiment experiment, JsonNode calibration) {
		ObjectNode file = NODES.objectNode().put("experiment", experiment.id());
		file.set("calibratedAt", PythonValues.get(calibration, "at"));
		file.put("kind", KIND);
		file.put("how", HOW);
		file.put("inputs", Designs.RECORDED_INPUTS);
		file.putObject("window").put("warmupS", WINDOW.warmup()).put("measuredS", WINDOW.measured());
		this.stamp.get().onto(file);
		file.putObject("objective").put("p95Ms", Objective.P95_MS).put("minSuccess", Objective.MIN_SUCCESS);
		file.putObject("coresTolerance")
			.put("share", CoresTolerance.SHARE)
			.put("floorCores", CoresTolerance.FLOOR_CORES);
		return file;
	}

}
