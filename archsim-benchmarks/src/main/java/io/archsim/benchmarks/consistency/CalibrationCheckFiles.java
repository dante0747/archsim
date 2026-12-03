package io.archsim.benchmarks.consistency;

import java.nio.file.Path;
import java.util.List;

import io.archsim.benchmarks.HarnessLog;
import io.archsim.benchmarks.resimulation.DerivedFiles;
import io.archsim.benchmarks.results.KeptRun;

/**
 * The kept runs' {@code calibration-check.json}, each beside its run's
 * {@code comparison.json}: {@code calibration-check}, written as {@link DerivedFiles}
 * writes a derived file, with what each run's model contradicts in the log.
 */
public final class CalibrationCheckFiles {

	private final DerivedFiles files;

	/**
	 * Files of some checks.
	 * @param check the kept runs' check
	 * @param log the log, a line per run
	 */
	public CalibrationCheckFiles(CalibrationCheck check, HarnessLog log) {
		this.files = new DerivedFiles(new DerivedFiles.Derivation(KeptRun.CALIBRATION_CHECK, check::of,
				CheckSummary::of, "no calibration staircase"), log);
	}

	/**
	 * Writes the checks of the kept runs that have none, or whose file holds other
	 * figures than today's.
	 * @param runs the runs
	 * @return the files written, in the runs' order; a run without a calibration
	 * staircase has none
	 */
	public List<Path> write(List<KeptRun> runs) {
		return this.files.write(runs);
	}

	/**
	 * Writes every kept run's check again, stamped anew, though a file's figures are
	 * today's.
	 * @param runs the runs
	 * @return the files written, in the runs' order; a run without a calibration
	 * staircase has none
	 */
	public List<Path> rewrite(List<KeptRun> runs) {
		return this.files.rewrite(runs);
	}

}
