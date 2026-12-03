package io.archsim.benchmarks.consistency;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.JsonText;
import io.archsim.benchmarks.experiments.Experiment;
import io.archsim.benchmarks.experiments.Experiments;
import io.archsim.benchmarks.resimulation.CheckStamp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * A run's model against its own calibration: the model simulated at each rate of the
 * staircase, against the median of the passes at that rate. The model is stubbed: each
 * rate's summary is written below.
 */
class CalibrationCheckTests {

	private static final Experiment JAVA_MIXED = Experiments.standard().get("java-mixed");

	private static final CheckStamp STAMP = new CheckStamp("1.6.4", JsonText.read("{\"commit\": \"abc\"}"),
			Clock.fixed(Instant.parse("2026-12-02T12:00:00Z"), ZoneOffset.UTC));

	/** Two rates, each run twice, with the containers' busy cores in every pass. */
	private static final String STAIRCASE = """
			[{"rateRps": 50, "k6": {"p50": 2.0, "p95": 4.0, "successRate": 1.0},
			  "resources": {"containers": {"api-java": {"cores": 0.10}, "postgres": {"cores": 0.04}}}},
			 {"rateRps": 1000.0, "k6": {"p50": 0.5, "p95": 1.5, "successRate": 1.0},
			  "resources": {"containers": {"api-java": {"cores": 0.40}, "postgres": {"cores": 0.20}}}},
			 {"rateRps": 1000.0, "k6": {"p50": 0.7, "p95": 2.5, "successRate": 1.0},
			  "resources": {"containers": {"api-java": {"cores": 0.50}, "postgres": {"cores": 0.30}}}},
			 {"rateRps": 50, "k6": {"p50": 2.2, "p95": 4.4, "successRate": 1.0},
			  "resources": {"containers": {"api-java": {"cores": 0.12}, "postgres": {"cores": 0.06}}}}]""";

	/** The same staircase as protocol v5 kept it, without the containers' resources. */
	private static final String STAIRCASE_WITHOUT_RESOURCES = """
			[{"rateRps": 50, "k6": {"p50": 2.0, "p95": 4.0, "successRate": 1.0}},
			 {"rateRps": 1000.0, "k6": {"p50": 0.5, "p95": 1.5, "successRate": 1.0}},
			 {"rateRps": 1000.0, "k6": {"p50": 0.7, "p95": 2.5, "successRate": 1.0}},
			 {"rateRps": 50, "k6": {"p50": 2.2, "p95": 4.4, "successRate": 1.0}}]""";

	/**
	 * The model's median at the top pass without client latency, under the measured one.
	 */
	private static final String ROOM = """
			{"rateRps": 1000.0, "measuredP50": 0.6, "modelP50WithoutClientLatency": 0.5, "residualMs": 0.0}""";

	private static final String LIGHT = """
			{"p50": 2.0, "p95": 4.0, "successRate": 1.0,
			 "resources": {"api": {"cores": 0.12}, "db": {"cores": 0.05}}}""";

	private static final String TOP = """
			{"p50": 0.66, "p95": 2.2, "successRate": 1.0,
			 "resources": {"api": {"cores": 0.50}, "db": {"cores": 0.26}}}""";

	@Test
	void of_aStaircase_takesEachRatesMedianOverItsPassesInLoadOrder() {
		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, TOP)).of(JAVA_MIXED, calibration(STAIRCASE, ROOM))
			.orElseThrow();

		JsonNode top = file.get("rates").get(1);
		assertThat(file.get("rates").valueStream().map((rate) -> rate.get("rateRps").doubleValue()))
			.containsExactly(50.0, 1000.0);
		assertThat(top.get("passes").intValue()).isEqualTo(2);
		assertThat(top.at("/measured/p50").doubleValue()).isCloseTo(0.6, within(1e-9));
		assertThat(top.at("/measured/cores/api-java").doubleValue()).isCloseTo(0.45, within(1e-9));
	}

	@Test
	void of_aStaircase_givesTheModelsFiguresByContainer() {
		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, TOP)).of(JAVA_MIXED, calibration(STAIRCASE, ROOM))
			.orElseThrow();

		JsonNode top = file.get("rates").get(1);
		assertThat(top.at("/model/p95").doubleValue()).isEqualTo(2.2);
		assertThat(top.at("/model/cores/postgres").doubleValue()).isEqualTo(0.26);
	}

	@Test
	void of_aStaircase_givesEachFiguresErrorAgainstTheMeasuredOne() {
		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, TOP)).of(JAVA_MIXED, calibration(STAIRCASE, ROOM))
			.orElseThrow();

		JsonNode top = file.get("rates").get(1);
		assertThat(top.at("/error/p50").doubleValue()).isCloseTo(0.1, within(1e-9));
		assertThat(top.at("/error/cores/api-java").doubleValue()).isCloseTo(0.05 / 0.45, within(1e-9));
	}

	@Test
	void of_aStaircase_simulatesEachRateOnceWithTheCalibrationsInputs() {
		List<Call> calls = Collections.synchronizedList(new ArrayList<>());
		JsonNode calibration = calibration(STAIRCASE, ROOM);

		new CalibrationCheck((experiment, inputs, rate) -> {
			calls.add(new Call(inputs, rate.doubleValue()));
			return JsonText.object(LIGHT);
		}, () -> STAMP).of(JAVA_MIXED, calibration);

		assertThat(calls).containsExactlyInAnyOrder(new Call(calibration.get("inputs"), 50.0),
				new Call(calibration.get("inputs"), 1000.0));
	}

	@Test
	void of_aModelMatchingItsCalibration_isConsistent() {
		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, TOP)).of(JAVA_MIXED, calibration(STAIRCASE, ROOM))
			.orElseThrow();

		assertThat(file.at("/checks/objective/pass").booleanValue()).isTrue();
		assertThat(file.at("/checks/clientNetwork/pass").booleanValue()).isTrue();
		assertThat(file.at("/checks/cores/pass").booleanValue()).isTrue();
		assertThat(file.at("/checks/consistent").booleanValue()).isTrue();
	}

	// a model saturated at a rate its stack served well within the objective
	@Test
	void of_aModelMissingTheObjectiveWhereTheStackMetIt_isNotConsistent() {
		String saturated = """
				{"p50": 1452.2, "p95": 1916.1, "successRate": 0.69,
				 "resources": {"api": {"cores": 0.50}, "db": {"cores": 0.26}}}""";

		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, saturated)).of(JAVA_MIXED, calibration(STAIRCASE, ROOM))
			.orElseThrow();

		assertThat(file.at("/checks/objective/pass").booleanValue()).isFalse();
		assertThat(file.at("/checks/objective/missedAt").valueStream().map(JsonNode::doubleValue))
			.containsExactly(1000.0);
		assertThat(file.at("/checks/consistent").booleanValue()).isFalse();
	}

	// python-wide's top passes missed the objective too (p95 158 ms, 91% success), so the
	// model's saturation there is no contradiction of the objective
	@Test
	void of_aStackMissingTheObjectiveAtItsTopPass_judgesOnlyTheRatesItMet() {
		String saturated = """
				{"p50": 1452.2, "p95": 1916.1, "successRate": 0.18,
				 "resources": {"api": {"cores": 0.50}, "db": {"cores": 0.26}}}""";
		JsonNode calibration = calibration(
				STAIRCASE.replace("\"p95\": 2.5,", "\"p95\": 158.3,").replace("\"p95\": 1.5,", "\"p95\": 158.3,"),
				ROOM);

		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, saturated)).of(JAVA_MIXED, calibration).orElseThrow();

		JsonNode objective = file.at("/checks/objective");
		assertThat(objective.get("pass").booleanValue()).isTrue();
		assertThat(objective.get("judgedAt").valueStream().map(JsonNode::doubleValue)).containsExactly(50.0);
		assertThat(objective.get("missedAt")).isEmpty();
	}

	// a check the calibration cannot make is not made, rather than passed
	@Test
	void of_aStackMeetingTheObjectiveNowhere_judgesNoObjective() {
		JsonNode calibration = calibration(STAIRCASE.replace("\"successRate\": 1.0", "\"successRate\": 0.9"), ROOM);

		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, TOP)).of(JAVA_MIXED, calibration).orElseThrow();

		assertThat(file.at("/checks/objective").isNull()).isTrue();
		assertThat(file.at("/checks/consistent").booleanValue()).isTrue();
	}

	// no resources, no anchor, and a stack that met the objective nowhere: consistency is
	// not judged, rather than passed with no evidence
	@Test
	void of_aCalibrationWhereNoCheckCanBeMade_judgesNoConsistency() {
		JsonNode calibration = JsonText.read("{\"at\": \"2026-10-30T10:00:00Z\", \"staircase\": "
				+ STAIRCASE_WITHOUT_RESOURCES.replace("\"successRate\": 1.0", "\"successRate\": 0.9")
				+ ", \"inputs\": {}}");

		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, TOP)).of(JAVA_MIXED, calibration).orElseThrow();

		assertThat(file.at("/checks/consistent").isNull()).isTrue();
	}

	// the anchor clamps the client's latency at zero: the model is slower than the stack
	// before the network is added
	@Test
	void of_aModelMedianAboveTheMeasuredOneWithoutTheClientNetwork_leavesItNoRoom() {
		String noRoom = """
				{"rateRps": 1000.0, "measuredP50": 0.5, "modelP50WithoutClientLatency": 0.55, "residualMs": 0.05}""";

		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, TOP)).of(JAVA_MIXED, calibration(STAIRCASE, noRoom))
			.orElseThrow();

		JsonNode network = file.at("/checks/clientNetwork");
		assertThat(network.get("pass").booleanValue()).isFalse();
		assertThat(network.get("excess").doubleValue()).isCloseTo(0.1, within(1e-9));
		assertThat(file.at("/checks/consistent").booleanValue()).isFalse();
	}

	@Test
	void of_aModelP95WithinTheToleranceWhereTheStackMetTheObjective_passesTheP95Check() {
		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, TOP)).of(JAVA_MIXED, calibration(STAIRCASE, ROOM))
			.orElseThrow();

		assertThat(file.at("/checks/p95/pass").booleanValue()).isTrue();
	}

	// chain's model at its top pass: the tail far from the measured one, here too high
	@Test
	void of_aModelP95OutsideTheTolerance_failsTheP95CheckNamingTheRate() {
		String wide = """
				{"p50": 0.66, "p95": 9.0, "successRate": 1.0,
				 "resources": {"api": {"cores": 0.50}, "db": {"cores": 0.26}}}""";

		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, wide)).of(JAVA_MIXED, calibration(STAIRCASE, ROOM))
			.orElseThrow();

		JsonNode p95 = file.at("/checks/p95");
		assertThat(p95.get("pass").booleanValue()).isFalse();
		assertThat(p95.at("/worst/rateRps").doubleValue()).isEqualTo(1000.0);
		assertThat(p95.at("/worst/ratio").doubleValue()).isCloseTo(4.5, within(1e-9));
		assertThat(file.at("/checks/consistent").booleanValue()).isFalse();
	}

	// 4.9 against 2.0 ms is further off by its factor but within 3 ms; 9.0 against 4.2 is
	// outside both: the check fails at 50 req/s, and names it
	@Test
	void of_aFailingRateAndAPassingOneFurtherOffByItsFactor_namesTheFailingRate() {
		String outside = """
				{"p50": 2.0, "p95": 9.0, "successRate": 1.0,
				 "resources": {"api": {"cores": 0.12}, "db": {"cores": 0.05}}}""";
		String withinByMilliseconds = """
				{"p50": 0.66, "p95": 4.9, "successRate": 1.0,
				 "resources": {"api": {"cores": 0.50}, "db": {"cores": 0.26}}}""";

		ObjectNode file = check(Map.of(50.0, outside, 1000.0, withinByMilliseconds))
			.of(JAVA_MIXED, calibration(STAIRCASE, ROOM))
			.orElseThrow();

		assertThat(file.at("/checks/p95/pass").booleanValue()).isFalse();
		assertThat(file.at("/checks/p95/worst/rateRps").doubleValue()).isEqualTo(50.0);
		assertThat(file.at("/checks/p95/worst/within").booleanValue()).isFalse();
	}

	// the stack's own p95 missed the objective at its top pass: no tolerance is judged
	// there
	@Test
	void of_aRateTheStackMissedTheObjectiveAt_judgesNoP95There() {
		String wide = """
				{"p50": 0.66, "p95": 900.0, "successRate": 1.0,
				 "resources": {"api": {"cores": 0.50}, "db": {"cores": 0.26}}}""";
		JsonNode calibration = calibration(
				STAIRCASE.replace("\"p95\": 2.5,", "\"p95\": 158.3,").replace("\"p95\": 1.5,", "\"p95\": 158.3,"),
				ROOM);

		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, wide)).of(JAVA_MIXED, calibration).orElseThrow();

		assertThat(file.at("/checks/p95/pass").booleanValue()).isTrue();
		assertThat(file.at("/checks/p95/worst/rateRps").doubleValue()).isEqualTo(50.0);
	}

	@Test
	void of_busyCoresBeyondTheTolerance_failNamingTheWorstPartAndRate() {
		String busy = """
				{"p50": 0.66, "p95": 2.2, "successRate": 1.0,
				 "resources": {"api": {"cores": 0.80}, "db": {"cores": 0.27}}}""";

		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, busy)).of(JAVA_MIXED, calibration(STAIRCASE, ROOM))
			.orElseThrow();

		JsonNode cores = file.at("/checks/cores");
		assertThat(cores.get("pass").booleanValue()).isFalse();
		assertThat(cores.at("/worst/container").stringValue()).isEqualTo("api-java");
		assertThat(cores.at("/worst/rateRps").doubleValue()).isEqualTo(1000.0);
		assertThat(cores.at("/worst/model").doubleValue()).isEqualTo(0.80);
	}

	// calibrations before the anchor was kept have no model median at the top pass
	@Test
	void of_aCalibrationWithoutAnAnchor_judgesNoClientNetwork() {
		JsonNode calibration = JsonText
			.read("{\"at\": \"2026-10-30T10:00:00Z\", \"staircase\": " + STAIRCASE + ", \"inputs\": {}}");

		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, TOP)).of(JAVA_MIXED, calibration).orElseThrow();

		assertThat(file.at("/checks/clientNetwork").isNull()).isTrue();
		assertThat(file.at("/checks/consistent").booleanValue()).isTrue();
	}

	// protocol v5 read no container's resources in its passes
	@Test
	void of_passesWithoutResources_judgeNoCores() {
		JsonNode calibration = calibration(STAIRCASE_WITHOUT_RESOURCES, ROOM);

		ObjectNode file = check(Map.of(50.0, LIGHT, 1000.0, TOP)).of(JAVA_MIXED, calibration).orElseThrow();

		assertThat(file.at("/checks/cores").isNull()).isTrue();
		assertThat(file.at("/checks/consistent").booleanValue()).isTrue();
	}

	// a campaign checks each experiment hours apart: each file names what produced it
	// then
	@Test
	void of_eachFile_isStampedWithTheStampAsItIsMade() {
		Iterator<String> commits = List.of("abc", "def").iterator();
		CalibrationCheck check = new CalibrationCheck((experiment, inputs, rate) -> JsonText.object(LIGHT),
				() -> new CheckStamp("1.6.4", JsonText.read("{\"commit\": \"" + commits.next() + "\"}"),
						STAMP.clock()));
		JsonNode calibration = calibration(STAIRCASE, ROOM);

		ObjectNode first = check.of(JAVA_MIXED, calibration).orElseThrow();
		ObjectNode second = check.of(JAVA_MIXED, calibration).orElseThrow();

		assertThat(first.at("/provenance/commit").stringValue()).isEqualTo("abc");
		assertThat(second.at("/provenance/commit").stringValue()).isEqualTo("def");
	}

	// the first protocols calibrated in two passes and kept no staircase
	@Test
	void of_aCalibrationWithoutAStaircase_isEmpty() {
		JsonNode calibration = JsonText.read("{\"inputs\": {}}");

		assertThat(check(Map.of()).of(JAVA_MIXED, calibration)).isEmpty();
	}

	// a stub of the model: each rate's summary
	private static CalibrationCheck check(Map<Double, String> summaries) {
		return new CalibrationCheck(
				(experiment, inputs, rate) -> JsonText
					.object(Objects.requireNonNull(summaries.get(rate.doubleValue()), "no summary at " + rate)),
				() -> STAMP);
	}

	private static JsonNode calibration(String staircase, String anchor) {
		return JsonText.read("{\"at\": \"2026-11-23T02:14:01Z\", \"staircase\": " + staircase
				+ ", \"inputs\": {\"anchor\": " + anchor + "}}");
	}

	/**
	 * One simulation the check asked for.
	 *
	 * @param inputs the inputs it simulated
	 * @param rateRps the load
	 */
	private record Call(JsonNode inputs, double rateRps) {
	}

}
