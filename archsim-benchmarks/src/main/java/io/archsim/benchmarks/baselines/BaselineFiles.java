package io.archsim.benchmarks.baselines;

import java.nio.file.Path;
import java.util.List;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.HarnessLog;
import io.archsim.benchmarks.resimulation.DerivedFiles;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.model.text.PythonText;

/**
 * The kept runs' {@code baselines.json}, each beside its run's {@code comparison.json}:
 * {@code baselines}, written as {@link DerivedFiles} writes a derived file, with each
 * run's three knees in the log.
 */
public final class BaselineFiles {

	private final DerivedFiles files;

	/**
	 * Files of some baselines.
	 * @param baselines the kept runs' baselines
	 * @param log the log, a line per run
	 */
	public BaselineFiles(Baselines baselines, HarnessLog log) {
		this.files = new DerivedFiles(
				new DerivedFiles.Derivation(KeptRun.BASELINES, baselines::of, BaselineFiles::summary, "no calibration"),
				log);
	}

	/**
	 * Writes the baselines of the kept runs that have none, or whose file holds other
	 * figures than today's.
	 * @param runs the runs
	 * @return the files written, in the runs' order; a run without a calibration has none
	 */
	public List<Path> write(List<KeptRun> runs) {
		return this.files.write(runs);
	}

	/**
	 * Writes every kept run's baselines again, stamped anew, though a file's figures are
	 * today's.
	 * @param runs the runs
	 * @return the files written, in the runs' order; a run without a calibration has none
	 */
	public List<Path> rewrite(List<KeptRun> runs) {
		return this.files.rewrite(runs);
	}

	// the three knees
	private static String summary(JsonNode file) {
		JsonNode baselines = file.get("baselines");
		return "knee by bottleneck arithmetic " + knee(baselines, Baselines.ARITHMETIC) + ", by the engine's "
				+ "estimate " + knee(baselines, Baselines.ESTIMATE) + ", by utilisation extrapolation "
				+ knee(baselines, Baselines.EXTRAPOLATION) + " req/s";
	}

	private static String knee(JsonNode baselines, String estimate) {
		return PythonText.str(baselines.get(estimate).get(Baselines.KNEE));
	}

}
