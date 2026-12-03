package io.archsim.benchmarks.results;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.values.PythonValues;
import io.archsim.model.text.PythonText;

/**
 * The development checks under {@code results/dev/}: each engine label's re-simulation of
 * the kept runs ({@code resimulate}), which the development page shows and a model change
 * is judged by (ADR-0126).
 */
public final class DevCheckFiles {

	/** A check's depth under {@code results/dev/}: its label, experiment and file. */
	private static final int CHECK_DEPTH = 3;

	private DevCheckFiles() {
	}

	/**
	 * Every development check under {@code results/dev/}: engine version, then
	 * experiment, then calibration time.
	 * @param results the results folder
	 * @return the checks
	 */
	public static Map<String, Map<String, Map<String, JsonNode>>> read(Path results) {
		Map<String, Map<String, Map<String, JsonNode>>> checks = new LinkedHashMap<>();
		for (Path file : files(results.resolve("dev"))) {
			JsonNode check = ResultFiles.read(file).orElseThrow();
			JsonNode at = PythonValues.get(check, "calibratedAt");
			String name = file.getFileName().toString();
			checks.computeIfAbsent(check.get("engineVersion").stringValue(), (engine) -> new LinkedHashMap<>())
				.computeIfAbsent(check.get("experiment").stringValue(), (experiment) -> new TreeMap<>())
				.put(PythonText.truthy(at) ? at.stringValue() : name.substring(0, name.length() - ".json".length()),
						check);
		}
		return checks;
	}

	// results/dev/<label>/<experiment>/<check>.json, in the order of their paths' parts
	private static List<Path> files(Path dev) {
		if (!Files.isDirectory(dev)) {
			return List.of();
		}
		try (Stream<Path> files = Files.walk(dev, CHECK_DEPTH)) {
			return files.filter((file) -> dev.relativize(file).getNameCount() == CHECK_DEPTH)
				.filter((file) -> file.getFileName().toString().endsWith(".json"))
				.sorted(Comparator.comparing((Path file) -> parts(dev.relativize(file)), DevCheckFiles::compareParts))
				.toList();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static List<String> parts(Path relative) {
		List<String> parts = new ArrayList<>();
		relative.forEach((part) -> parts.add(part.toString()));
		return parts;
	}

	private static int compareParts(List<String> left, List<String> right) {
		for (int i = 0; i < Math.min(left.size(), right.size()); i++) {
			int order = left.get(i).compareTo(right.get(i));
			if (order != 0) {
				return order;
			}
		}
		return Integer.compare(left.size(), right.size());
	}

}
