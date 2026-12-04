package io.archsim.benchmarks.probes;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.Logs;
import io.archsim.benchmarks.docker.Compose;
import io.archsim.benchmarks.docker.FakeDocker;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A repeat's probes: the threads read inside PostgreSQL's window, so that neither reading
 * counts the other's processes.
 */
class RepeatProbesTests {

	private static final Path FILE = Path.of("benchmarks", "compose.yaml");

	private static final String THREADS = "77\n/proc/1/task/1/schedstat:2000000 500000 12\n";

	@Test
	void begin_aStack_readsPostgresqlBeforeTheThreads() {
		FakeDocker docker = docker();

		new RepeatProbes(Compose.of(docker, FILE, Map.of(), new Logs().log()), new Logs().log()).begin(List.of("api"));

		assertThat(docker.commands()).first().asString().contains(" psql ");
		assertThat(docker.inputs()).last().isEqualTo(ThreadProbe.SCRIPT);
	}

	@Test
	void end_aStack_readsTheThreadsBeforePostgresql() {
		FakeDocker docker = docker();
		RepeatProbes probes = new RepeatProbes(Compose.of(docker, FILE, Map.of(), new Logs().log()), new Logs().log());
		RepeatProbes.Readings before = probes.begin(List.of("api"));
		int begun = docker.commands().size();

		probes.end(before);

		assertThat(docker.inputs().get(begun)).isEqualTo(ThreadProbe.SCRIPT);
		assertThat(docker.inputs()).last().isEqualTo(PostgresProcesses.SCRIPT);
	}

	// neither PostgreSQL's statistics nor any service's threads read: nothing to record
	@Test
	void end_nothingReadTwice_hasNoFields() {
		Logs logs = new Logs();
		RepeatProbes probes = new RepeatProbes(Compose.of(FakeDocker.silent(), FILE, Map.of(), logs.log()), logs.log());
		RepeatProbes.Readings before = probes.begin(List.of("api"));

		ObjectNode fields = probes.end(before);

		assertThat(fields.propertyNames()).isEmpty();
	}

	// PostgreSQL's statistics as JSON, its processes and every service's threads listed
	private static FakeDocker docker() {
		return FakeDocker.answeringInputs((command, input) -> {
			if (command.contains(" psql ")) {
				return FakeDocker.printing("{\"statements\": [], \"wal\": {}, \"database\": {}}");
			}
			return FakeDocker.printing(ThreadProbe.SCRIPT.equals(input) ? THREADS : "");
		});
	}

}
