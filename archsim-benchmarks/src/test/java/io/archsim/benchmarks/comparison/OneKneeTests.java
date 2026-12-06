package io.archsim.benchmarks.comparison;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.JsonText;
import io.archsim.benchmarks.RepositoryLayout;
import io.archsim.benchmarks.experiments.Objective;
import io.archsim.benchmarks.values.PythonValues;
import io.archsim.engine.sweep.Knee;
import io.archsim.engine.sweep.SweepRow;
import io.archsim.model.document.Objectives;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * /accuracy's knee and the engine's are one (ADR-0119): on every ladder the experiments
 * measured, {@link Knees#gridKnee} finds the knee the engine's {@link Knee} finds against
 * the same objective, below or above the ladder where it does, and between the same two
 * steps, to the tenth of a request a second it is written to.
 */
class OneKneeTests {

	private static final Objectives OBJECTIVE = new Objectives(Objective.P95_MS, null, Objective.MIN_SUCCESS, null,
			null);

	/** The decimals /accuracy writes a knee's load to. */
	private static final int KNEE_DECIMALS = 1;

	@TestFactory
	Stream<DynamicTest> gridKnee_eachLadderMeasured_isTheEnginesKnee() throws IOException {
		List<Path> measured = new ArrayList<>();
		try (Stream<Path> files = Files.walk(RepositoryLayout.current().results(), 2)) {
			files.filter((file) -> file.getFileName().toString().equals("measured.json"))
				.sorted()
				.forEach(measured::add);
		}
		assertThat(measured).isNotEmpty();
		return measured.stream()
			.map((file) -> DynamicTest.dynamicTest(Objects.requireNonNull(file.getParent()).getFileName().toString(),
					() -> assertOneKnee(file)));
	}

	// a ladder's knee, found by /accuracy and by the engine
	private static void assertOneKnee(Path file) throws IOException {
		List<JsonNode> steps = new ArrayList<>();
		JsonText.read(Files.readString(file)).path("steps").forEach(steps::add);
		JsonNode accuracy = Knees.gridKnee(steps);
		JsonNode engine = asAccuracyWritesIt(Knee.of(steps.stream().map(OneKneeTests::row).toList(), OBJECTIVE));

		assertThat(PythonValues.equal(accuracy, engine)).as("/accuracy's knee %s, the engine's %s", accuracy, engine)
			.isTrue();
	}

	// the engine's knee as /accuracy writes one: its load to a tenth of a request a
	// second, how it was found, and the steps either side of it, or the one it lies
	// below or above
	private static ObjectNode asAccuracyWritesIt(Knee knee) {
		ObjectNode written = JsonNodeFactory.instance.objectNode();
		Double rps = knee.rps();
		written.set("kneeRps",
				(rps != null) ? PythonValues.round(PythonValues.number(rps), KNEE_DECIMALS) : PythonValues.none());
		written.put("bound", knee.bound().json());
		if (knee.bound() == Knee.Bound.INTERPOLATED) {
			written.putArray("between").add(knee.met()).add(knee.missed());
		}
		else if (knee.bound() == Knee.Bound.BELOW) {
			written.put("belowRps", knee.missed());
		}
		else {
			written.put("aboveRps", knee.met());
		}
		return written;
	}

	// a measured step as a sweep's step: its load, p95 and success, completed
	private static SweepRow row(JsonNode step) {
		double rps = step.path("offeredRps").doubleValue();
		JsonNode p95 = step.path("p95");
		JsonNode success = step.path("successRate");
		return new SweepRow(rps, rps, 0.0, null, p95.isNumber() ? p95.doubleValue() : null, null, null,
				success.isNumber() ? success.doubleValue() : null, null, null, null, null, "measured");
	}

}
