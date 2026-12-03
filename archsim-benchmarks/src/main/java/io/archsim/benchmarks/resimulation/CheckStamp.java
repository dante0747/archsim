package io.archsim.benchmarks.resimulation;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.history.GitRepository;
import io.archsim.benchmarks.provenance.EngineBuild;
import io.archsim.benchmarks.provenance.MachineName;
import io.archsim.benchmarks.provenance.Provenance;
import io.archsim.benchmarks.results.Timestamps;
import io.archsim.benchmarks.values.PythonValues;

/**
 * What names a development check, a range fit, or a file derived from a kept run (its
 * baselines, its calibration check): the engine's label it is written under, what
 * produced it and the clock that dates it.
 *
 * @param label the label ({@link DevLabels}), which names the folder under
 * {@code results/dev/}
 * @param provenance the commit, trees, build and machine
 * ({@link io.archsim.benchmarks.provenance.Provenance})
 * @param clock the clock
 */
public record CheckStamp(String label, JsonNode provenance, Clock clock) {

	/** A stamped file's keys, which two files of the same figures may differ in. */
	private static final List<String> KEYS = List.of("at", "engineVersion", "provenance");

	/**
	 * Copies the provenance.
	 */
	public CheckStamp {
		provenance = provenance.deepCopy();
	}

	/**
	 * The stamp of what runs now in a repository: its commit and trees, the engine's
	 * build in this process and this machine.
	 * @param label the label
	 * @param repository the repository's root
	 * @param clock the clock
	 * @return the stamp
	 */
	public static CheckStamp of(String label, Path repository, Clock clock) {
		Provenance provenance = new Provenance(new GitRepository(repository), MachineName.current(),
				EngineBuild.current().orElse(null));
		return new CheckStamp(label, provenance.of(), clock);
	}

	/**
	 * Writes the stamp onto a file, after what it holds already: when it was made
	 * ({@code at}), by which engine version ({@code engineVersion}) and by which build
	 * ({@code provenance}).
	 * @param file the file's value, changed in place
	 * @return the file
	 */
	public ObjectNode onto(ObjectNode file) {
		file.put("at", Timestamps.now(this.clock));
		file.put("engineVersion", this.label);
		file.set("provenance", this.provenance.deepCopy());
		return file;
	}

	/**
	 * Whether two stamped files hold the same figures: everything but when, by which
	 * engine version and by which build each was made.
	 * @param one a file's value
	 * @param other another's
	 * @return whether they differ in their stamp at most
	 */
	public static boolean sameFigures(JsonNode one, JsonNode other) {
		return PythonValues.equal(withoutStamp(one), withoutStamp(other));
	}

	private static JsonNode withoutStamp(JsonNode file) {
		if (!file.isObject()) {
			return file;
		}
		ObjectNode figures = ((ObjectNode) file).deepCopy();
		KEYS.forEach(figures::remove);
		return figures;
	}

}
