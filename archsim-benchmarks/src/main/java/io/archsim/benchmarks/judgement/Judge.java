package io.archsim.benchmarks.judgement;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.mechanism.MechanismChecks;
import io.archsim.benchmarks.provenance.Provenance;
import io.archsim.benchmarks.results.CalibratedRuns;
import io.archsim.benchmarks.results.DevCheckFiles;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.benchmarks.results.KeptRuns;
import io.archsim.benchmarks.results.ResultFiles;

/**
 * A model change judged in-sample by ADR-0126's rules: two engine labels' development
 * checks of the same kept runs ({@code resimulate}), paired by run. It judges the knee,
 * the three checks of how the model reaches it ({@link MechanismChecks}) and, when asked,
 * each run's consistency with its calibration ({@link #CALIBRATION}), and refuses what it
 * cannot judge before any work.
 */
public final class Judge {

	/** The check of each run's consistency with its calibration, as a target. */
	public static final String CALIBRATION = "calibration";

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private static final int SHORT_BUILD = 8;

	private final Sources sources;

	private final List<RunCheck> runChecks;

	private final @Nullable String runningBuild;

	private Judge(Sources sources, List<RunCheck> runChecks, @Nullable String runningBuild) {
		this.sources = sources;
		this.runChecks = List.copyOf(runChecks);
		this.runningBuild = runningBuild;
	}

	/**
	 * A judge of the development checks under a results folder, by the knee and the three
	 * checks of how the model reaches it.
	 * @param results the results folder
	 * @return the judge
	 */
	public static Judge of(Path results) {
		return new Judge(new Sources(results, DevCheckFiles.read(results), CalibratedRuns.of(results)),
				MechanismChecks.NAMES.stream().map((name) -> (RunCheck) new MechanismCheck(name)).toList(), null);
	}

	/**
	 * The same judge, also comparing each run's consistency with its calibration: its
	 * committed {@code calibration-check.json}, which the earlier label's build must have
	 * written, against the check of the engine in this process, which must be the later
	 * label's build.
	 * @param today a kept run's check on the engine in this process
	 * ({@link io.archsim.benchmarks.consistency.CalibrationCheck#of})
	 * @param build that engine's build ({@code provenance.javaBuild}); empty when
	 * unknown, which no judgement accepts
	 * @return the judge
	 */
	public Judge withCalibration(Function<KeptRun, Optional<ObjectNode>> today, String build) {
		List<RunCheck> judged = new ArrayList<>(this.runChecks);
		judged.add(new CalibrationConsistency(today));
		return new Judge(this.sources, judged, build);
	}

	/**
	 * Refuses a judgement that cannot be made, before any work: a label with no
	 * development checks, two with no counted run in common, a target this judge does not
	 * judge, and a calibration compared across builds the labels do not name.
	 * @param before the engine label before the change
	 * @param after the engine label after it
	 * @param targets what the change named as what it improves
	 * @throws IllegalArgumentException naming what cannot be judged
	 */
	public void requireJudgeable(String before, String after, List<String> targets) {
		if (PairedRuns.of(label(before), label(after)).runs().isEmpty()) {
			throw new IllegalArgumentException(
					"no counted kept run that both " + before + " and " + after + " re-simulated");
		}
		List<String> judged = new ArrayList<>(List.of(Judgement.KNEE));
		this.runChecks.forEach((check) -> judged.add(check.name()));
		if (targets.contains(CALIBRATION) && !judged.contains(CALIBRATION)) {
			throw new IllegalArgumentException("--target " + CALIBRATION + " needs --calibration");
		}
		Judgement.requireJudged(judged, targets);
		if (this.runningBuild != null) {
			requireCalibrationBuilds(before, after, this.runningBuild);
		}
	}

	/**
	 * The verdict on a change.
	 * @param before the engine label before the change
	 * @param after the engine label after it
	 * @param targets what the change named as what it improves ({@link Judgement#KNEE}, a
	 * check's name, or {@link #CALIBRATION})
	 * @return the judgement
	 * @throws IllegalArgumentException for what {@link #requireJudgeable} refuses
	 */
	public Judgement judge(String before, String after, List<String> targets) {
		requireJudgeable(before, after, targets);
		PairedRuns.Pairing pairing = PairedRuns.of(label(before), label(after));
		List<JudgedRun> runs = pairing.runs().stream().map(this::located).toList();
		List<CheckJudgement> judged = this.runChecks.stream()
			.map((check) -> CheckJudgement.of(check.name(), runs.stream().map(check::verdicts).toList()))
			.toList();
		return new Judgement(new Judgement.Runs(pairing.runs().size(), pairing.disturbed(), pairing.unpaired()),
				KneeJudgement.of(pairing.runs()), judged, targets);
	}

	private Map<String, Map<String, JsonNode>> label(String label) {
		Map<String, Map<String, JsonNode>> byExperiment = this.sources.checks().get(label);
		if (byExperiment == null) {
			throw new IllegalArgumentException("no development checks of '" + label + "' (one of "
					+ String.join(", ", this.sources.checks().keySet()) + ")");
		}
		return byExperiment;
	}

	// the committed checks the earlier label's build, then this engine the later label's;
	// a build that cannot be told is no match
	private void requireCalibrationBuilds(String before, String after, String running) {
		Set<String> committed = committedCalibrationBuilds();
		String earlier = build(before);
		if (committed.contains("") || earlier.isEmpty()) {
			throw new IllegalArgumentException("--calibration: cannot tell which build wrote the committed "
					+ "calibration checks or " + before + "'s checks");
		}
		if (!committed.equals(Set.of(earlier))) {
			throw new IllegalArgumentException("--calibration: the committed calibration checks were written by "
					+ shortBuilds(committed) + ", not by " + before + "'s build (" + shortBuild(earlier) + ")");
		}
		String later = build(after);
		if (later.isEmpty() || running.isEmpty()) {
			throw new IllegalArgumentException("--calibration: cannot tell which build wrote " + after
					+ "'s checks or runs this engine: run them from the built jars");
		}
		if (!later.equals(running)) {
			throw new IllegalArgumentException(
					"--calibration: this engine's build (" + shortBuild(running) + ") is not " + after + "'s ("
							+ shortBuild(later) + "): run judge on the build that re-simulated " + after);
		}
	}

	// the one build a label's checks name
	private String build(String label) {
		Set<String> builds = new TreeSet<>();
		label(label).values().forEach((runs) -> runs.values().forEach((check) -> builds.add(buildOf(check))));
		if (builds.size() != 1) {
			throw new IllegalArgumentException(
					"--calibration: " + label + "'s checks name " + builds.size() + " builds, not one");
		}
		return builds.iterator().next();
	}

	private Set<String> committedCalibrationBuilds() {
		Set<String> builds = new TreeSet<>();
		KeptRuns.of(this.sources.results())
			.forEach((run) -> ResultFiles.read(run.file(KeptRun.CALIBRATION_CHECK))
				.ifPresent((check) -> builds.add(buildOf(check))));
		return builds;
	}

	// a run's checks under both labels, with its kept run and the cpusets it recorded
	private JudgedRun located(PairedRun run) {
		KeptRun kept = this.sources.calibratedRuns()
			.find(run.experiment(), run.calibratedAt())
			.orElseThrow(() -> new IllegalStateException(
					"no kept run of " + run.experiment() + " calibrated at " + run.calibratedAt()));
		return new JudgedRun(run, kept, ResultFiles.read(kept.file(KeptRun.ENVIRONMENT)).orElse(NODES.objectNode()));
	}

	// none for a file that names no build
	private static String buildOf(JsonNode file) {
		return file.path("provenance").path(Provenance.BUILD).stringValue("");
	}

	private static String shortBuilds(Set<String> builds) {
		return builds.isEmpty() ? "no build" : String.join(", ", builds.stream().map(Judge::shortBuild).toList());
	}

	private static String shortBuild(String build) {
		return build.substring(0, Math.min(SHORT_BUILD, build.length()));
	}

	/**
	 * What a judge reads, once.
	 *
	 * @param results the results folder
	 * @param checks the development checks by label, experiment and calibration time
	 * @param calibratedRuns the kept runs by calibration time
	 */
	private record Sources(Path results, Map<String, Map<String, Map<String, JsonNode>>> checks,
			CalibratedRuns calibratedRuns) {

	}

}
