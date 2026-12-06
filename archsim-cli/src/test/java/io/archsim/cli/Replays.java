package io.archsim.cli;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.cli.RecordedCases.Ran;
import io.archsim.engine.parity.CostDepartures;
import io.archsim.engine.parity.EstimateDepartures;
import io.archsim.engine.parity.KafkaSizingDepartures;
import io.archsim.engine.parity.KneeDepartures;
import io.archsim.engine.parity.KneeTextDepartures;
import io.archsim.model.text.PythonJson;
import io.archsim.parity.ApiPriceDepartures;
import io.archsim.parity.JsonDiff;
import io.archsim.parity.SchemaDepartures;
import io.archsim.parity.UpgradeNoteDepartures;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The recorded cases of a command ({@link RecordedCases}) as tests: Java must do what the
 * frozen engine's CLI did, word for word in its lines; its JSON with the same values as
 * the golden files compare them ({@link JsonDiff}: numbers to a relative 1e-9, an integer
 * and a float alike, keys in any order; a cost as {@link CostDepartures} compares one,
 * ADR-0074), laid out as {@code json.dumps(value, indent=2)} lays it out. What it prints
 * is compared as the frozen engine would have printed it at its schema
 * ({@link SchemaDepartures}), with the slots and CPU it counted for a database that
 * flushes its commits and a cache ({@link EstimateDepartures}, ADR-0089 and ADR-0092),
 * and with the breaking point it found ({@link KneeDepartures} and, in its text,
 * {@link KneeTextDepartures}, ADR-0119).
 */
final class Replays {

	/** Python's JSON, NaN and the infinities included, as json.dumps writes them. */
	private static final JsonMapper JSON = JsonMapper.builder()
		.enable(JsonReadFeature.ALLOW_NON_NUMERIC_NUMBERS)
		.build();

	private static final String COST = "cost";

	private static final Pattern INPUT_DIGEST = Pattern.compile("inputDigest=[0-9a-f]{12}");

	private static final Pattern RESULT_DIGEST = Pattern.compile("resultDigest=[0-9a-f]{12}");

	private Replays() {
	}

	/**
	 * Each recorded case of a command run in Java, as a test: the same exit code, the
	 * same text on standard error and output, and the same files written. Left out: a
	 * case where Python crashed (its {@code crash}), whose Java answer is a departure
	 * tested with the command; a usage error, whose words are picocli's
	 * ({@link #usageErrors}); and the departures the command's tests name.
	 * @param command the command, such as {@code validate}
	 * @param folder where the cases' files are written
	 * @param departures the names of the cases the command's tests check otherwise
	 * @return a test for each case
	 */
	static Stream<DynamicTest> of(String command, Path folder, String... departures) {
		return of(command, folder, UnaryOperator.identity(), departures);
	}

	/**
	 * Each recorded case of a command run in Java, as a test, against what Python printed
	 * as Java prints it: for a command whose text names what differs by design, such as
	 * the engine's version.
	 * @param command the command, such as {@code check}
	 * @param folder where the cases' files are written
	 * @param asJavaPrints Python's text (standard output and error, a file) as Java
	 * prints it
	 * @param departures the names of the cases the command's tests check otherwise
	 * @return a test for each case
	 */
	static Stream<DynamicTest> of(String command, Path folder, UnaryOperator<String> asJavaPrints,
			String... departures) {
		Set<String> skipped = Set.of(departures);
		return RecordedCases.of(command)
			.stream()
			.filter((recorded) -> !recorded.has("crash") && !recorded.has("usage")
					&& !skipped.contains(recorded.get("name").stringValue()))
			.map((recorded) -> DynamicTest.dynamicTest(recorded.get("name").stringValue(),
					() -> assertReplayed(recorded, folder, asJavaPrints)));
	}

	// a case run in Java exits as Python's did, and prints and writes what it did
	private static void assertReplayed(JsonNode recorded, Path folder, UnaryOperator<String> asJavaPrints)
			throws IOException {
		Ran java = RecordedCases.run(recorded, folder);
		String stderr = asJavaPrints.apply(recorded.get("stderr").stringValue());
		String stdout = asJavaPrints.apply(recorded.get("stdout").stringValue());
		// a check's failure names its breaking point on standard error, and the step
		// of its load grid on standard output
		// and what upgrading the recorded design changed comes first on standard error
		JsonNode design = recorded.path("design");
		String err = KneeTextDepartures.asRecorded(
				SchemaDepartures.asRecordedText(UpgradeNoteDepartures.errorAsRecorded(java.err(), design)), stderr,
				KneeTextDepartures.gridStep(stdout));

		assertThat(List.of(java.exitCode(), err)).containsExactly(recorded.get("exitCode").intValue(), stderr);
		Departing departing = new Departing(withoutDepartingDigests(design), design);
		assertSameText(stdout, java.out(), departing);
		assertSameFiles(recorded.path("files"), java.written(), asJavaPrints, departing);
	}

	/**
	 * Each usage error recorded of a command, as a test: the same exit code, 2, nothing
	 * on standard output and picocli's words on standard error.
	 * @param command the command, such as {@code export}
	 * @param folder where the cases' files are written
	 * @return a test for each case
	 */
	static Stream<DynamicTest> usageErrors(String command, Path folder) {
		return RecordedCases.of(command)
			.stream()
			.filter((recorded) -> recorded.has("usage"))
			.map((recorded) -> DynamicTest.dynamicTest(recorded.get("name").stringValue(), () -> {
				Ran java = RecordedCases.run(recorded, folder);

				assertThat(List.of(java.exitCode(), java.out())).containsExactly(recorded.get("exitCode").intValue(),
						recorded.get("stdout").stringValue());
				assertThat(java.err()).isNotBlank();
			}));
	}

	/**
	 * Each recorded case of a command whose file Python could not read (missing, or not
	 * JSON: it crashed, exit code 1), run in Java, as a test: the same exit code and
	 * standard output, and a one-line refusal on standard error that names the file.
	 * @param command the command, such as {@code validate}
	 * @param folder where the cases' files are written
	 * @return a test for each case
	 */
	static Stream<DynamicTest> unreadableFiles(String command, Path folder) {
		return RecordedCases.of(command)
			.stream()
			.filter((recorded) -> recorded.path("crash").stringValue("").startsWith("JSONDecodeError")
					|| recorded.path("crash").stringValue("").startsWith("FileNotFoundError"))
			.map((recorded) -> DynamicTest.dynamicTest(recorded.get("name").stringValue(), () -> {
				Ran java = RecordedCases.run(recorded, folder);

				assertThat(List.of(java.exitCode(), java.out())).containsExactly(recorded.get("exitCode").intValue(),
						recorded.get("stdout").stringValue());
				assertThat(java.err().lines()).singleElement()
					.asString()
					.matches("Cannot read \\{(design|missing)\\}: .+");
			}));
	}

	// JSON (a design, a report without its notes on the upgrade of the design it ran) by
	// its values and Python's layout, a Kafka broker's size read as the frozen engine
	// sized it, the estimate of a database that flushes its commits and of a cache as the
	// frozen engine counted them, and a sweep's knee as it found it (KneeDepartures);
	// anything else word for word, with Python's line ends, without the digests a run
	// prints where they depart and a check's breaking point read as Python's where it
	// departs (KneeTextDepartures)
	private static void assertSameText(String python, String java, Departing departing) {
		String text = java.replace("\r\n", "\n");
		if (!python.startsWith("{") && !python.startsWith("[")) {
			String read = KneeTextDepartures.asRecorded(SchemaDepartures.asRecordedText(text), python);
			assertThat(departing.digests().apply(read)).isEqualTo(departing.digests().apply(python));
			return;
		}
		JsonNode expected = JSON.readTree(python);
		JsonNode printed = JSON.readTree(text);
		JsonNode withoutUpgrades = printed.has("reportVersion")
				? UpgradeNoteDepartures.reportAsRecorded(printed, departing.design()) : printed;
		JsonNode estimated = EstimateDepartures.asRecorded(withoutUpgrades, expected);
		JsonNode sized = KafkaSizingDepartures.asRecorded(estimated, expected);
		JsonNode departed = SchemaDepartures.asRecorded(KneeDepartures.asRecorded(sized, expected), expected);
		JsonNode compared = withCostAsFrozen(expected, departed);
		// both NaN is the same value: json.dumps and Java print it alike, but the golden
		// files' comparison, like Python's, finds NaN unequal to itself
		assertThat(JsonDiff.differences(expected, compared))
			.filteredOn((pointer) -> !(isNan(expected.at(pointer)) && isNan(compared.at(pointer))))
			.isEmpty();
		assertThat(text).isEqualTo(PythonJson.writeIndented(printed, indent(python)) + "\n");
	}

	// a design's analysis or a run's report holds a cost, compared with its departures
	// put back
	private static JsonNode withCostAsFrozen(JsonNode expected, JsonNode printed) {
		if (!(printed instanceof ObjectNode object) || !object.path(COST).isObject()) {
			return printed;
		}
		ObjectNode copy = object.deepCopy();
		copy.set(COST,
				CostDepartures.comparable(expected.path(COST), object.path(COST), CostDepartures.Departing.NONE));
		return copy;
	}

	/**
	 * Text a run printed without the digests that depart: its input's, a design at the
	 * current schema where Python's was 1.7 (ADR-0074, ADR-0081); and its result's for a
	 * design that prices a third-party API at 0, which the run's parts record as unset
	 * (ADR-0081). A report written to a file checks both digests (ReportComparison).
	 * @param design the design the case ran
	 * @return what leaves them out of a text
	 */
	private static UnaryOperator<String> withoutDepartingDigests(JsonNode design) {
		boolean pricedAtZero = ApiPriceDepartures.pricesAnApiAtZero(design);
		return (text) -> {
			String without = INPUT_DIGEST.matcher(text).replaceAll("inputDigest=");
			return pricedAtZero ? RESULT_DIGEST.matcher(without).replaceAll("resultDigest=") : without;
		};
	}

	private static boolean isNan(JsonNode value) {
		return value.isNumber() && Double.isNaN(value.doubleValue());
	}

	// the spaces Python indented its JSON by: two for what it printed and most files, one
	// for a recording of Prometheus responses
	private static int indent(String python) {
		String second = python.lines().skip(1).findFirst().orElse("");
		return second.length() - second.stripLeading().length();
	}

	private static void assertSameFiles(JsonNode recorded, Map<String, String> written,
			UnaryOperator<String> asJavaPrints, Departing departing) {
		assertThat(written.keySet()).containsAll(recorded.propertyNames());
		for (Map.Entry<String, JsonNode> file : recorded.properties()) {
			assertSameText(asJavaPrints.apply(file.getValue().stringValue()), written.getOrDefault(file.getKey(), ""),
					departing);
		}
	}

	/**
	 * How a case's text departs by design from what Python printed.
	 *
	 * @param digests leaves out of a text the digests that depart
	 * @param design the design the case ran, as recorded, whose upgrade's notes a report
	 * it wrote leaves out ({@link UpgradeNoteDepartures})
	 */
	private record Departing(UnaryOperator<String> digests, JsonNode design) {

	}

}
