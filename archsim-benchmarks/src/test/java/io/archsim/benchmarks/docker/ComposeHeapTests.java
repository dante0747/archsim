package io.archsim.benchmarks.docker;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;
import io.archsim.benchmarks.RepositoryLayout;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * java-small-heap's one difference from java-mixed (ADR-0129): its service runs the Java
 * image's own command on a quarter of the heap, G1 kept. The service reports no heap in
 * {@code /stats}, so a smoke test cannot check it, and the command that names it is
 * {@code compose.yaml}'s.
 */
class ComposeHeapTests {

	private static final Pattern SERVICE = Pattern.compile("^  ([\\w-]+):\\s*$");

	private static final Pattern ENTRYPOINT = Pattern.compile("^\\s*entrypoint: (\\[.*])\\s*$");

	private static final Pattern IMAGE_ENTRYPOINT = Pattern.compile("^ENTRYPOINT (\\[.*])\\s*$");

	private static final Path COMPOSE = RepositoryLayout.current().compose();

	private static final Map<String, String> QUARTER_HEAP = Map.of("-Xms1g", "-Xms256m", "-Xmx1g", "-Xmx256m");

	// java-mixed's and java-narrow's: G1 on a heap of 1 GiB, as the runtime's image says
	@Test
	void dockerfile_theJavaImage_runsG1OnAOneGibibyteHeap() {
		assertThat(imageEntrypoint()).contains("-XX:+UseG1GC", "-Xms1g", "-Xmx1g");
	}

	// every other service runs its image's own command
	@Test
	void compose_theOneServiceWithACommandOfItsOwn_isJavaSmallHeapsOnAQuarterOfTheHeap() {
		List<String> quarter = imageEntrypoint().stream()
			.map((argument) -> QUARTER_HEAP.getOrDefault(argument, argument))
			.toList();

		assertThat(entrypoints()).containsExactly(Map.entry("api-java-small-heap", quarter));
	}

	// each service that sets an entrypoint, and its arguments
	private static List<Map.Entry<String, List<String>>> entrypoints() {
		List<Map.Entry<String, List<String>>> found = new ArrayList<>();
		String service = "";
		for (String line : lines(COMPOSE)) {
			Matcher name = SERVICE.matcher(line);
			Matcher entrypoint = ENTRYPOINT.matcher(line);
			if (name.matches()) {
				service = name.group(1);
			}
			else if (entrypoint.matches()) {
				found.add(Map.entry(service, arguments(entrypoint.group(1))));
			}
		}
		return found;
	}

	private static List<String> imageEntrypoint() {
		return lines(COMPOSE.resolveSibling("service-java").resolve("Dockerfile")).stream()
			.map(IMAGE_ENTRYPOINT::matcher)
			.filter(Matcher::matches)
			.map((entrypoint) -> arguments(entrypoint.group(1)))
			.findFirst()
			.orElseThrow();
	}

	// an exec form's arguments: a JSON array of strings
	private static List<String> arguments(String array) {
		return JsonText.read(array).valueStream().map(JsonNode::stringValue).toList();
	}

	private static List<String> lines(Path file) {
		try {
			return Files.readAllLines(file, StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
