package io.archsim.benchmarks.machine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.JsonText;
import io.archsim.benchmarks.experiments.Experiment;
import io.archsim.benchmarks.experiments.Experiments;
import io.archsim.benchmarks.results.ResultFiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * What sets an experiment's tail near its knee, on pg-mixed's stack as a test plays it,
 * its latest measured knee at 4,000 req/s: steps at shares of the knee, then the echo
 * ladder on the health endpoint at the same loads. The measured steps are stubbed: a
 * campaign's measurement is tested on its own.
 */
class TailCheckTests {

	private static final Experiment PG_MIXED = Experiments.standard().get("pg-mixed");

	private static final JsonNode PROVENANCE = JsonText.read("{\"commit\": \"abc\", \"dirty\": false}");

	private static final String STACK_DOWN = "--profile postgres down -v --remove-orphans";

	@Test
	void plan_anExperiment_givesALoadForEachShareOfItsMeasuredKnee(@TempDir Path results) throws IOException {
		knee(results, "4000.0");

		TailCheck.Plan plan = TailCheck.plan(results, PG_MIXED, TailCheck.FRACTIONS);

		assertThat(plan.rates()).containsExactly(2000L, 3000L, 3600L, 4000L, 4400L);
	}

	// what a held-out experiment measures stays unseen until its campaign, on a frozen
	// engine, has measured it
	@Test
	void plan_aHeldOutExperimentItsCampaignHasNotMeasured_isRefused(@TempDir Path results) {
		Experiment heldOut = Experiments.standard().get("go-pool");

		assertThatIllegalArgumentException().isThrownBy(() -> TailCheck.plan(results, heldOut, TailCheck.FRACTIONS))
			.withMessage("go-pool is held out and has no comparison: it stays sealed until its campaign, "
					+ "on a frozen engine, has measured it");
	}

	// java-mixed's set was predicted, measured and published: nothing of it is unseen
	@Test
	void plan_aHeldOutExperimentItsCampaignMeasured_givesALoadForEachShare(@TempDir Path results) throws IOException {
		knee(results, "java-mixed", "5000.0");

		TailCheck.Plan plan = TailCheck.plan(results, Experiments.standard().get("java-mixed"), TailCheck.FRACTIONS);

		assertThat(plan.rates()).containsExactly(2500L, 3750L, 4500L, 5000L, 5500L);
	}

	@Test
	void plan_anExperimentNeverCompared_isRefused(@TempDir Path results) {
		assertThatIllegalArgumentException().isThrownBy(() -> TailCheck.plan(results, PG_MIXED, TailCheck.FRACTIONS))
			.withMessage("pg-mixed has no comparison: run its campaign first");
	}

	// its latest run found no knee among the loads it measured
	@Test
	void plan_aComparisonWithoutAMeasuredKnee_isRefused(@TempDir Path results) throws IOException {
		knee(results, "null");

		assertThatIllegalArgumentException().isThrownBy(() -> TailCheck.plan(results, PG_MIXED, TailCheck.FRACTIONS))
			.withMessage("pg-mixed's latest comparison has no measured knee");
	}

	// 0.0001 of 4,000 req/s rounds to none
	@ParameterizedTest
	@ValueSource(doubles = { 0.0, -0.5, Double.NaN, Double.POSITIVE_INFINITY, 0.0001 })
	void plan_aShareThatGivesNoLoad_isRefused(double share, @TempDir Path results) throws IOException {
		knee(results, "4000.0");

		assertThatIllegalArgumentException().isThrownBy(() -> TailCheck.plan(results, PG_MIXED, List.of(0.5, share)))
			.withMessage("each share of pg-mixed's knee must give a load of at least 1 req/s, not " + share);
	}

	@Test
	void plan_noShares_isRefused(@TempDir Path results) throws IOException {
		knee(results, "4000.0");

		assertThatIllegalArgumentException().isThrownBy(() -> TailCheck.plan(results, PG_MIXED, List.of()))
			.withMessage("no share of pg-mixed's knee to measure at");
	}

	@Test
	void run_aPlan_measuresEachLoad(@TempDir Path results) throws IOException {
		List<Long> measured = new ArrayList<>();

		JsonNode check = checked(new FakeStack(results), results, measured);

		assertThat(measured).containsExactly(2000L, 3000L, 3600L, 4000L, 4400L);
		assertThat(check.get("steps").valueStream().map((step) -> step.get("offeredRps").longValue()))
			.containsExactly(2000L, 3000L, 3600L, 4000L, 4400L);
	}

	// k6 against the health endpoint, which does no work: the latency the testbed and the
	// service's HTTP stack add
	@Test
	void run_aPlan_runsTheEchoLadderOnTheHealthEndpointAtTheSameLoads(@TempDir Path results) throws IOException {
		FakeStack stack = new FakeStack(results);

		JsonNode check = checked(stack, results, new ArrayList<>());

		assertThat(stack.docker().commands()).filteredOn((command) -> command.contains("MIX=health:1")).hasSize(5);
		assertThat(check.get("echo").valueStream().map((step) -> step.get("offeredRps").longValue()))
			.containsExactly(2000L, 3000L, 3600L, 4000L, 4400L);
		assertThat(check.at("/echo/0/p95").doubleValue()).isEqualTo(9.0);
	}

	@Test
	void run_aPlan_recordsItsFieldsInOrder(@TempDir Path results) throws IOException {
		JsonNode check = checked(new FakeStack(results), results, new ArrayList<>());

		assertThat(check.propertyNames()).containsExactly("experiment", "at", "how", "breakdown", "knee", "provenance",
				"environment", "steps", "echo");
	}

	@Test
	void run_aPlan_recordsTheKneeAndItsShares(@TempDir Path results) throws IOException {
		JsonNode check = checked(new FakeStack(results), results, new ArrayList<>());

		assertThat(check.get("knee"))
			.isEqualTo(JsonText.read("{\"measuredRps\": 4000.0, \"fractions\": [0.5, 0.75, 0.9, 1.0, 1.1]}"));
	}

	@Test
	void run_aPlan_recordsWhatMeasuredIt(@TempDir Path results) throws IOException {
		JsonNode check = checked(new FakeStack(results), results, new ArrayList<>());

		assertThat(check.get("provenance")).isEqualTo(PROVENANCE);
	}

	// the machine's environment names the Node.js service's image; the check names its
	// experiment's, as a campaign's environment.json does
	@Test
	void run_aJavaExperiment_recordsItsServicesImage(@TempDir Path results) throws IOException {
		knee(results, "java-mixed", "5000.0");
		TailCheck.Plan plan = TailCheck.plan(results, Experiments.standard().get("java-mixed"), List.of(0.5));

		Path written = check(new FakeStack(results), new ArrayList<>()).run(results, plan, PROVENANCE);

		assertThat(ResultFiles.read(written).orElseThrow().at("/environment/images/service").stringValue())
			.startsWith("eclipse-temurin:21-jre-alpine + Spring Boot");
	}

	// an investigation asks k6 where each request's time went, the echo ladder included
	@Test
	void run_aPlan_asksK6ForTheBreakdown(@TempDir Path results) throws IOException {
		FakeStack stack = new FakeStack(results);

		JsonNode check = checked(stack, results, new ArrayList<>());

		assertThat(stack.docker().commands()).filteredOn((command) -> command.contains("MIX=health:1"))
			.hasSize(5)
			.allMatch((command) -> command.contains(" -e BREAKDOWN=1 "));
		assertThat(check.get("breakdown").booleanValue()).isTrue();
	}

	// as a campaign measures: k6 without the breakdown's cost
	@Test
	void run_aPlanWithoutTheBreakdown_leavesItOut(@TempDir Path results) throws IOException {
		FakeStack stack = new FakeStack(results);
		TailCheck.Plan plan = plan(results).withoutBreakdown();

		Path written = check(stack, new ArrayList<>()).run(results, plan, PROVENANCE);

		assertThat(stack.docker().commands()).noneMatch((command) -> command.contains("BREAKDOWN"));
		assertThat(ResultFiles.read(written).orElseThrow().get("breakdown").booleanValue()).isFalse();
	}

	// the CPUs k6 and each container had, as the stack was started with them
	@Test
	void run_aPlan_recordsTheCpusItsStackRanOn(@TempDir Path results) throws IOException {
		JsonNode check = checked(new FakeStack(results), results, new ArrayList<>());

		assertThat(check.at("/environment/cpusets/k6").stringValue()).isEqualTo("0,1,3,6,7");
		assertThat(check.at("/environment/cpusets/api").stringValue()).isEqualTo("2");
	}

	@Test
	void run_aPlan_writesAFileNamedAfterItsStartAndTheExperiment(@TempDir Path results) throws IOException {
		TailCheck.Plan plan = plan(results);

		Path written = check(new FakeStack(results), new ArrayList<>()).run(results, plan, PROVENANCE);

		assertThat(written)
			.isEqualTo(results.resolve("investigations").resolve("2026-11-13T12-34-56Z-pg-mixed-tail.json"));
	}

	@Test
	void run_aPlan_stopsTheStackAfterwards(@TempDir Path results) throws IOException {
		FakeStack stack = new FakeStack(results);

		checked(stack, results, new ArrayList<>());

		assertThat(stack.docker().commands().getLast()).endsWith(STACK_DOWN);
	}

	@Test
	void run_aStepThatFails_stillStopsTheStack(@TempDir Path results) throws IOException {
		FakeStack stack = new FakeStack(results);
		TailCheck check = new TailCheck(stack.tools(), (running, k6) -> (experiment, rps) -> {
			throw new IllegalStateException("k6 failed");
		});
		TailCheck.Plan plan = plan(results);

		assertThatIllegalStateException().isThrownBy(() -> check.run(results, plan, PROVENANCE));
		assertThat(stack.docker().commands().getLast()).endsWith(STACK_DOWN);
	}

	private static JsonNode checked(FakeStack stack, Path results, List<Long> measured) throws IOException {
		Path written = check(stack, measured).run(results, plan(results), PROVENANCE);
		return ResultFiles.read(written).orElseThrow();
	}

	// the check, each step stubbed and its load kept
	private static TailCheck check(FakeStack stack, List<Long> measured) {
		return new TailCheck(stack.tools(), (running, k6) -> (experiment, rps) -> {
			measured.add(rps);
			return step(rps);
		});
	}

	// pg-mixed at the default shares of its knee
	private static TailCheck.Plan plan(Path results) throws IOException {
		knee(results, "4000.0");
		return TailCheck.plan(results, PG_MIXED, TailCheck.FRACTIONS);
	}

	private static ObjectNode step(long rps) {
		return JsonText.object("{\"offeredRps\": " + rps + ", \"p95\": 12.0}");
	}

	// pg-mixed's latest comparison, with its measured knee as written
	private static void knee(Path results, String kneeRps) throws IOException {
		knee(results, "pg-mixed", kneeRps);
	}

	// an experiment's latest comparison, with its measured knee as written
	private static void knee(Path results, String experiment, String kneeRps) throws IOException {
		Path folder = Files.createDirectories(results.resolve(experiment));
		Files.writeString(folder.resolve("comparison.json"),
				"{\"measuredKnee\": {\"kneeRps\": " + kneeRps + ", \"bound\": \"interpolated\"}}");
	}

}
