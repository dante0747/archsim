package io.archsim.benchmarks;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;

import io.archsim.benchmarks.consistency.CalibrationCheck;
import io.archsim.benchmarks.judgement.Judge;
import io.archsim.benchmarks.judgement.Judgement;
import io.archsim.benchmarks.mechanism.MechanismChecks;
import io.archsim.benchmarks.provenance.Provenance;
import io.archsim.benchmarks.resimulation.CheckStamp;
import io.archsim.engine.version.EngineVersions;

/**
 * {@code judge}: a model change judged in-sample by ADR-0126's rules, from two engine
 * labels' development checks of the same kept runs ({@code resimulate}), without Docker.
 * It logs each rule's counts and p-values and the verdict, and exits with
 * {@link #REGRESSES} when the change regresses.
 */
@Command(name = "judge",
		description = "judge a model change by ADR-0126's rules: two engine labels' development checks of the same "
				+ "kept runs, paired by run (no Docker); exits with " + JudgeCommand.REGRESSES
				+ " when the change regresses",
		mixinStandardHelpOptions = true, version = Benchmarks.VERSION)
final class JudgeCommand implements Callable<Integer> {

	/**
	 * The exit code of a change that regresses, apart from a failure's 1 and a usage
	 * error's 2.
	 */
	static final int REGRESSES = 3;

	@Spec
	private CommandSpec spec = CommandSpec.create();

	@Option(names = "--before", required = true, paramLabel = "LABEL",
			description = "the engine label before the change, a folder of results/dev/")
	private String before = "";

	@Option(names = "--after", required = true, paramLabel = "LABEL", description = "the engine label after the change")
	private String after = "";

	@Option(names = "--target", paramLabel = "TARGET",
			description = "what the change named, before the labels were compared, as what it improves (rule 3): "
					+ Judgement.KNEE + ", " + MechanismChecks.CORES + ", " + MechanismChecks.SHAPE + ", "
					+ MechanismChecks.BOTTLENECK + " or " + Judge.CALIBRATION + "; repeat it for several")
	private List<String> targets = new ArrayList<>();

	@Option(names = "--calibration",
			description = "also judge each run's consistency with its calibration: the committed "
					+ "calibration-check.json, which the earlier label's build must have written, against this "
					+ "engine's, which must be the later label's; run it after resimulate and before "
					+ "calibration-check --rewrite (it simulates every run's staircase)")
	private boolean calibration;

	private final RepositoryLayout layout;

	private final HarnessLog log;

	JudgeCommand(RepositoryLayout layout, HarnessLog log) {
		this.layout = layout;
		this.log = log;
	}

	@Override
	public Integer call() {
		Judge judge = judgeOrRefuse();
		this.log.line("judge: " + this.after + " against " + this.before);
		Judgement judgement = judge.judge(this.before, this.after, this.targets);
		judgement.lines().forEach(this.log::line);
		return judgement.regresses() ? REGRESSES : 0;
	}

	// the judge, with what it is asked to judge refused before any work when it cannot be
	private Judge judgeOrRefuse() {
		Judge judge = Judge.of(this.layout.results());
		if (this.calibration) {
			CheckStamp stamp = CheckStamp.of(EngineVersions.ENGINE, this.layout.root(), this.log.clock());
			judge = judge.withCalibration(CalibrationCheck.onTheEngine(() -> stamp)::of,
					stamp.provenance().path(Provenance.BUILD).stringValue(""));
		}
		try {
			judge.requireJudgeable(this.before, this.after, this.targets);
		}
		catch (IllegalArgumentException ex) {
			throw new ParameterException(this.spec.commandLine(), ex.getMessage(), ex);
		}
		return judge;
	}

}
