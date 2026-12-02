package io.archsim.tools.workflows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;

/**
 * One of the repository's GitHub workflows, as its file in {@code .github/workflows} has
 * it, for the tests that hold a workflow to what it must do.
 *
 * @param file the workflow's file name
 * @param fields its fields, as YAML reads them
 */
public record Workflow(String file, Map<?, ?> fields) {

	private static final Path ROOT = Path.of(System.getProperty("archsim.repoRoot", "..")).toAbsolutePath().normalize();

	/**
	 * A workflow with the fields given.
	 * @param file the workflow's file name
	 * @param fields its fields, as YAML reads them
	 */
	public Workflow {
		// not Map.copyOf, which refuses the nulls YAML reads (pull_request:)
		fields = Collections.unmodifiableMap(fields);
	}

	/**
	 * Reads a workflow from its file.
	 * @param file the file's name in {@code .github/workflows}
	 * @return the workflow
	 * @throws IOException when the file cannot be read
	 */
	public static Workflow read(String file) throws IOException {
		return parse(file,
				Files.readString(ROOT.resolve(".github").resolve("workflows").resolve(file), StandardCharsets.UTF_8));
	}

	// a workflow from its text
	static Workflow parse(String file, String text) {
		return new Workflow(file, mapping(file, new Yaml().load(text)));
	}

	/**
	 * The ids of its jobs.
	 * @return the ids
	 */
	public Set<String> jobIds() {
		return jobs().keySet().stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet());
	}

	/**
	 * A job's fields.
	 * @param id the job's id
	 * @return its fields
	 */
	public Map<?, ?> job(String id) {
		return mapping(this.file + ": job " + id, jobs().get(id));
	}

	/**
	 * A job's step that runs a script, by the step's name.
	 * @param job the job's id
	 * @param name the step's name
	 * @return the step, with the shell it names itself, or none ({@code ""})
	 * @throws IllegalStateException when the job has no such step
	 */
	public WorkflowStep step(String job, String name) {
		Map<?, ?> step = steps(job).stream()
			.filter((candidate) -> name.equals(candidate.get("name")))
			.findFirst()
			.orElseThrow(() -> new IllegalStateException(this.file + ": job " + job + " has no step " + name));
		if (step.get("run") instanceof String script) {
			return new WorkflowStep(Objects.toString(step.get("shell"), ""), script, variables(step.get("env")),
					Map.of());
		}
		throw new IllegalStateException(this.file + ": step " + name + " runs no script");
	}

	/**
	 * A variable the workflow's own {@code env} sets for every job.
	 * @param name the variable's name
	 * @return its value
	 */
	public String env(String name) {
		Object value = mapping(this.file + ": env", this.fields.get("env")).get(name);
		if (value == null) {
			throw new IllegalStateException(this.file + ": env sets no " + name);
		}
		return String.valueOf(value);
	}

	private Map<?, ?> jobs() {
		return mapping(this.file + ": jobs", this.fields.get("jobs"));
	}

	private List<Map<?, ?>> steps(String job) {
		if (job(job).get("steps") instanceof List<?> steps) {
			return steps.stream()
				.<Map<?, ?>>map((step) -> mapping(this.file + ": a step of job " + job, step))
				.toList();
		}
		throw new IllegalStateException(this.file + ": job " + job + " has no steps");
	}

	// a step's env as the workflow writes it, its expressions not worked out
	private static Map<String, String> variables(@Nullable Object env) {
		if (env == null) {
			return Map.of();
		}
		return mapping("a step's env", env).entrySet()
			.stream()
			.collect(Collectors.toUnmodifiableMap((variable) -> String.valueOf(variable.getKey()),
					(variable) -> Objects.toString(variable.getValue(), "")));
	}

	private static Map<?, ?> mapping(String where, @Nullable Object node) {
		if (node instanceof Map<?, ?> mapping) {
			return mapping;
		}
		throw new IllegalStateException(where + " is not a mapping: " + node);
	}

}
