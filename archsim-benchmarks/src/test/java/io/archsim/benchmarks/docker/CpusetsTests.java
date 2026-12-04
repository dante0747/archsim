package io.archsim.benchmarks.docker;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import io.archsim.benchmarks.JsonText;
import io.archsim.benchmarks.RepositoryLayout;
import io.archsim.benchmarks.experiments.Experiment;
import io.archsim.benchmarks.experiments.Experiments;

import static org.assertj.core.api.Assertions.assertThat;

class CpusetsTests {

	private static final Cpusets COMPOSE = Cpusets.declaredIn(RepositoryLayout.current().compose());

	@ParameterizedTest
	@MethodSource("stacks")
	void of_eachStack_pinsEveryContainerAndK6(String stack) {
		Map<String, String> sets = COMPOSE.of(stack, Map.of());

		assertThat(sets.keySet()).containsAll(Stacks.standard().containers(stack)).contains("k6");
	}

	@Test
	void of_noVariables_isComposesDefaultsAndTheRunnersK6() {
		Map<String, String> sets = COMPOSE.of("postgres", Map.of());

		assertThat(sets).containsExactly(Map.entry("api", "2"), Map.entry("postgres", "4,5"),
				Map.entry("k6", "0,1,6,7"));
	}

	// k6 stays off the service's hyperthread sibling
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "cache | 0,6,7", "kafka | 6,7" })
	void of_eachStack_givesK6TheCpusTheStackLeavesFree(String stack, String k6) {
		Map<String, String> sets = COMPOSE.of(stack, Map.of());

		assertThat(sets).containsEntry("k6", k6);
	}

	@Test
	void of_variablesSet_takesThem() {
		Map<String, String> sets = COMPOSE.of("kafka", Map.of("BENCH_CPUS_POSTGRES", "0-3", "BENCH_CPUS_K6", "4-7"));

		assertThat(sets).containsEntry("postgres", "0-3").containsEntry("k6", "4-7");
	}

	@ParameterizedTest
	@MethodSource("stacks")
	void of_aStacksDefaults_pinNoTwoContainersToTheSameCpu(String stack) {
		List<Integer> cpus = COMPOSE.of(stack, Map.of())
			.values()
			.stream()
			.flatMap((cpuset) -> Cpusets.cpus(cpuset).stream())
			.toList();

		assertThat(cpus).doesNotHaveDuplicates();
	}

	// calibration reads the service's CPUs against the /stats of the one k6 calls
	@ParameterizedTest
	@CsvSource({ "java-mixed, api-java, 2", "go-mixed, api-go, 2", "python-mixed, api-python, 2", "chain, gateway, 1",
			"python-cores, api-python-cores, 2", "python-wide, api-python-wide, 4", "go-pool, api-go-pool, 2" })
	void of_aHeldOutStacksService_hasItsCpus(String stack, String service, int cpus) {
		Map<String, String> sets = COMPOSE.of(stack, Map.of());

		assertThat(Cpusets.count(Objects.requireNonNull(sets.get(service)))).isEqualTo(cpus);
	}

	// python-mixed's service is on CPUs 2,3; these put it on 0,2 and on 0-3, and go-pool
	// keeps go-mixed's CPUs
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "python-cores | api-python-cores | 0,2 | 6,7",
			"python-wide | api-python-wide | 0-3 | 6,7", "go-pool | api-go-pool | 2,3 | 0,1,6,7" })
	void of_aStackOfTheSecondSet_isItsServicesCpusPostgresAndK6(String stack, String service, String cpus, String k6) {
		Map<String, String> sets = COMPOSE.of(stack, Map.of());

		assertThat(sets).containsExactly(Map.entry(service, cpus), Map.entry("postgres", "4,5"), Map.entry("k6", k6));
	}

	// java-mixed's and go-pool's services are on CPUs 2,3; java-narrow keeps CPU 2 alone,
	// leaving 3 idle
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "java-small-heap | api-java-small-heap | 2,3",
			"java-narrow | api-java-narrow | 2", "go-pool-6 | api-go-pool-6 | 2,3" })
	void of_aStackOfTheThirdSet_isItsServicesCpusPostgresAndK6(String stack, String service, String cpus) {
		Map<String, String> sets = COMPOSE.of(stack, Map.of());

		assertThat(sets).containsExactly(Map.entry(service, cpus), Map.entry("postgres", "4,5"),
				Map.entry("k6", "0,1,6,7"));
	}

	// the model's service node has the CPUs compose.yaml pins the service under test to
	@ParameterizedTest
	@MethodSource("experiments")
	void of_anExperimentsService_hasTheCpusItsDesignGivesIt(Experiment experiment) {
		Map<String, String> sets = COMPOSE.of(experiment.stack(), Map.of());
		String service = Stacks.standard().containers(experiment.stack()).getFirst();

		assertThat(Cpusets.count(Objects.requireNonNull(sets.get(service))))
			.isEqualTo(Experiments.standard().runtime(experiment).cpuCores());
	}

	// benchmark.yml shares the hosted runner's few CPUs out by naming every cpuset's
	// variable: a container it missed would keep compose.yaml's default
	@Test
	void variables_theBenchmarkWorkflow_namesEveryOne() throws IOException {
		Path workflow = RepositoryLayout.current().root().resolve(".github/workflows/benchmark.yml");
		String loop = Files.readAllLines(workflow, StandardCharsets.UTF_8)
			.stream()
			.filter((line) -> line.contains("for name in") && line.contains("BENCH_CPUS_"))
			.findFirst()
			.orElseThrow();
		String names = loop.substring(loop.indexOf("for name in") + "for name in".length(), loop.indexOf(';'));

		assertThat(COMPOSE.variables()).map((variable) -> variable.substring("BENCH_CPUS_".length()))
			.containsExactlyInAnyOrder(names.strip().split("\\s+"));
	}

	@Test
	void cpus_aList_isTheCpusItNames() {
		assertThat(Cpusets.cpus("0,1,3")).containsExactly(0, 1, 3);
	}

	@Test
	void cpus_aRange_isEveryCpuInIt() {
		assertThat(Cpusets.cpus("4-7")).containsExactly(4, 5, 6, 7);
	}

	@Test
	void recorded_anEnvironmentsCpusets_countsEachContainersCpus() {
		String environment = """
				{"cpusets": {"api-java": "2,3", "postgres": "4,5", "k6": "0,1,6,7", "api-python-wide": "0-3"}}""";

		assertThat(Cpusets.recorded(JsonText.read(environment))).containsEntry("api-java", 2)
			.containsEntry("k6", 4)
			.containsEntry("api-python-wide", 4)
			.hasSize(4);
	}

	// the first protocols recorded no cpusets
	@Test
	void recorded_anEnvironmentWithoutCpusets_isEmpty() {
		assertThat(Cpusets.recorded(JsonText.read("{\"cpu\": \"i7\"}"))).isEmpty();
	}

	@Test
	void recorded_noEnvironment_isEmpty() {
		assertThat(Cpusets.recorded(JsonText.read("null"))).isEmpty();
	}

	static Stream<String> stacks() {
		return Experiments.standard().stacks().keySet().stream();
	}

	static Stream<Experiment> experiments() {
		return Experiments.standard().all().stream();
	}

}
