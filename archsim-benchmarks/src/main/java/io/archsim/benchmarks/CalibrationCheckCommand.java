package io.archsim.benchmarks;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import io.archsim.benchmarks.consistency.CalibrationCheck;
import io.archsim.benchmarks.consistency.CalibrationCheckFiles;
import io.archsim.benchmarks.resimulation.CheckStamp;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.benchmarks.results.KeptRuns;
import io.archsim.engine.version.EngineVersions;

/**
 * {@code calibration-check}: simulates every kept run's model again at each rate of its
 * calibration staircase, sets it beside what the passes measured there, and writes the
 * check beside the run's comparison as {@code calibration-check.json} (ADR-0125), without
 * Docker. No recorded file changes.
 */
@Command(name = "calibration-check",
		description = "simulate every kept run's model at each rate of its calibration staircase and set it beside "
				+ "what the passes measured (calibration-check.json; no Docker)",
		mixinStandardHelpOptions = true, version = Benchmarks.VERSION)
final class CalibrationCheckCommand implements Callable<Integer> {

	@Option(names = "--rewrite",
			description = "write every file again, stamped anew; by default a file whose figures are today's "
					+ "stays as it is")
	private boolean rewrite;

	private final RepositoryLayout layout;

	private final HarnessLog log;

	CalibrationCheckCommand(RepositoryLayout layout, HarnessLog log) {
		this.layout = layout;
		this.log = log;
	}

	@Override
	public Integer call() {
		CheckStamp stamp = CheckStamp.of(EngineVersions.ENGINE, this.layout.root(), this.log.clock());
		CalibrationCheckFiles files = new CalibrationCheckFiles(CalibrationCheck.onTheEngine(() -> stamp), this.log);
		List<KeptRun> runs = KeptRuns.of(this.layout.results());
		List<Path> written = this.rewrite ? files.rewrite(runs) : files.write(runs);
		written.forEach((file) -> this.log.line("wrote " + this.layout.name(file)));
		this.log.line("calibration-check: " + written.size() + " of " + runs.size() + " kept runs' files written");
		return 0;
	}

}
