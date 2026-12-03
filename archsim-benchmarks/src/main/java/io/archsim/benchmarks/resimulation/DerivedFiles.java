package io.archsim.benchmarks.resimulation;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Function;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.HarnessLog;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.benchmarks.results.ResultFiles;

/**
 * A file derived from each kept run and written beside its comparison, such as
 * {@code baselines.json} or {@code calibration-check.json}. A file is written where there
 * is none or where today's harness and engine give other figures
 * ({@link CheckStamp#sameFigures}); one whose figures are today's stays as it is, with
 * the stamp of what first found them, so that running its command again changes nothing.
 * No recorded file is touched.
 */
public final class DerivedFiles {

	private final Derivation derivation;

	private final HarnessLog log;

	/**
	 * Files of a derivation.
	 * @param derivation the file, what derives it from a run, and its line in the log
	 * @param log the log, a line per run
	 */
	public DerivedFiles(Derivation derivation, HarnessLog log) {
		this.derivation = derivation;
		this.log = log;
	}

	/**
	 * Writes the files of the kept runs that have none, or whose file holds other figures
	 * than today's.
	 * @param runs the runs
	 * @return the files written, in the runs' order; a run it cannot be derived from has
	 * none
	 */
	public List<Path> write(List<KeptRun> runs) {
		return writeWhere(runs, (recorded, today) -> !CheckStamp.sameFigures(recorded, today));
	}

	/**
	 * Writes every kept run's file again, stamped anew, though a file's figures are
	 * today's.
	 * @param runs the runs
	 * @return the files written, in the runs' order; a run it cannot be derived from has
	 * none
	 */
	public List<Path> rewrite(List<KeptRun> runs) {
		return writeWhere(runs, (recorded, today) -> true);
	}

	private List<Path> writeWhere(List<KeptRun> runs, BiPredicate<JsonNode, JsonNode> stale) {
		List<Path> written = new ArrayList<>();
		for (KeptRun run : runs) {
			Optional<ObjectNode> today = this.derivation.derive().apply(run);
			if (today.isEmpty()) {
				this.log.line(run.name() + ": skipped, " + this.derivation.missing());
				continue;
			}
			this.log.line(run.name() + ": " + this.derivation.summary().apply(today.get()));
			Path file = run.file(this.derivation.name());
			Optional<JsonNode> recorded = ResultFiles.read(file);
			if (recorded.isEmpty() || stale.test(recorded.get(), today.get())) {
				ResultFiles.write(file, today.get());
				written.add(file);
			}
		}
		return written;
	}

	/**
	 * What a derived file is.
	 *
	 * @param name the file's name beside each run ({@link KeptRun#BASELINES} for
	 * {@code baselines.json})
	 * @param derive the file's value for a run; empty for a run it cannot be derived from
	 * @param summary the file in one line of the log
	 * @param missing what a run it cannot be derived from lacks, in the log's words
	 */
	public record Derivation(String name, Function<KeptRun, Optional<ObjectNode>> derive,
			Function<JsonNode, String> summary, String missing) {

	}

}
