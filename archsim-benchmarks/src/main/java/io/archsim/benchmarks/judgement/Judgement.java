package io.archsim.benchmarks.judgement;

import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.JsonNode;

import io.archsim.model.text.PythonFormat;

/**
 * ADR-0126's verdict on a model change, from its paired runs: it regresses when its knee
 * or any check regresses (rules 1 and 2); otherwise it improves only when each target it
 * named improves, every one by its own test (rule 3), and else it may merge switched off.
 * A verdict without the calibration's consistency says it was not judged.
 *
 * @param runs the runs paired, and those left out
 * @param knee rule 1's judgement
 * @param checks rule 2's judgement of each check
 * @param targets what the change named, before the labels were compared, as what it
 * improves: {@link #KNEE} or a check's name
 */
public record Judgement(Runs runs, KneeJudgement knee, List<CheckJudgement> checks, List<String> targets) {

	/** The target that is the knee rather than a check. */
	public static final String KNEE = "knee";

	private static final double PERCENT = 100;

	/**
	 * Copies the checks and the targets, each of which must be judged.
	 * @throws IllegalArgumentException for a target that is neither the knee nor a check
	 */
	public Judgement {
		checks = List.copyOf(checks);
		targets = List.copyOf(targets);
		List<String> judged = new ArrayList<>(List.of(KNEE));
		checks.forEach((check) -> judged.add(check.check()));
		requireJudged(judged, targets);
	}

	/**
	 * Whether the change makes the knee or any check worse.
	 * @return whether it regresses
	 */
	public boolean regresses() {
		return this.knee.regresses() || this.checks.stream().anyMatch(CheckJudgement::regresses);
	}

	/**
	 * Whether the change improves each target it named; never when it named none.
	 * @return whether it improves its targets
	 */
	public boolean improvesItsTargets() {
		return !this.targets.isEmpty() && this.targets.stream().allMatch(this::improves);
	}

	/**
	 * The verdict in words.
	 * @return what the change does, and what the rules let it do
	 */
	public String verdict() {
		String verdict = rulesVerdict();
		return judgesTheCalibration() ? verdict : verdict + "; the calibration's consistency was not judged";
	}

	/**
	 * The judgement as the log shows it: the runs, each rule's counts and p-values, then
	 * the verdict.
	 * @return the lines
	 */
	public List<String> lines() {
		List<String> lines = new ArrayList<>();
		lines.add("runs: " + this.runs.paired() + " paired; " + this.runs.disturbed() + " disturbed and "
				+ this.runs.unpaired() + " under one label only, left out");
		lines.add(KNEE + ": " + this.knee.improved() + " improved, " + this.knee.worsened() + " worsened, "
				+ this.knee.ties() + " ties (within " + KneeJudgement.NOISE.toPlainString() + "); sign test p = "
				+ p(this.knee.regressionP().doubleValue()) + " worse, " + p(this.knee.improvementP().doubleValue())
				+ " better; median absolute error " + share(this.knee.medianBefore()) + " to "
				+ share(this.knee.medianAfter()));
		this.checks.forEach((check) -> lines.add(check.check() + ": " + check.newlyPassing() + " newly passing, "
				+ check.newlyFailing() + " newly failing; McNemar p = " + p(check.regressionP().doubleValue())
				+ " worse, " + p(check.improvementP().doubleValue()) + " better"));
		if (!judgesTheCalibration()) {
			lines.add(Judge.CALIBRATION + ": not judged (judge --calibration)");
		}
		lines.add("targets: " + (this.targets.isEmpty() ? "none named" : String.join(", ", this.targets)));
		lines.add("verdict: " + verdict());
		return lines;
	}

	/**
	 * Refuses a target that is not judged.
	 * @param judged what is judged: the knee and each check
	 * @param targets what a change named as what it improves
	 * @throws IllegalArgumentException for a target that is not judged
	 */
	static void requireJudged(List<String> judged, List<String> targets) {
		for (String target : targets) {
			if (!judged.contains(target)) {
				throw new IllegalArgumentException(
						"no target '" + target + "' (one of " + String.join(", ", judged) + ")");
			}
		}
	}

	private String rulesVerdict() {
		if (regresses()) {
			return "regresses (" + String.join(", ", regressing()) + "): it does not merge as it is";
		}
		if (this.targets.isEmpty()) {
			return "no regression; it names no target, so it cannot be switched on (rule 3): it may merge "
					+ "switched off";
		}
		if (improvesItsTargets()) {
			return "improves its targets (" + String.join(", ", this.targets) + ") without a regression";
		}
		List<String> missed = this.targets.stream().filter((target) -> !improves(target)).toList();
		return "no regression, but " + String.join(", ", missed) + " did not improve (rule 3): it may merge "
				+ "switched off";
	}

	private boolean judgesTheCalibration() {
		return this.checks.stream().anyMatch((check) -> check.check().equals(Judge.CALIBRATION));
	}

	private boolean improves(String target) {
		if (KNEE.equals(target)) {
			return this.knee.improves();
		}
		return this.checks.stream()
			.filter((check) -> check.check().equals(target))
			.findFirst()
			.map(CheckJudgement::improves)
			.orElseThrow();
	}

	private List<String> regressing() {
		List<String> regressing = new ArrayList<>();
		if (this.knee.regresses()) {
			regressing.add(KNEE);
		}
		this.checks.stream().filter(CheckJudgement::regresses).map(CheckJudgement::check).forEach(regressing::add);
		return regressing;
	}

	private static String p(double value) {
		return PythonFormat.format(value, ".3g");
	}

	// 12.5%, or a dash without a median
	private static String share(JsonNode value) {
		return value.isNumber() ? PythonFormat.format(value.doubleValue() * PERCENT, ".1f") + "%" : "-";
	}

	/**
	 * The kept runs a judgement paired, and those it left out.
	 *
	 * @param paired the runs both labels re-simulated and the judgement counts
	 * @param disturbed the runs both re-simulated that were disturbed
	 * @param unpaired the runs only one of the labels re-simulated
	 */
	public record Runs(int paired, int disturbed, int unpaired) {

	}

}
