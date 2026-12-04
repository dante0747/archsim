package io.archsim.benchmarks.probes;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.archsim.benchmarks.Logs;
import io.archsim.benchmarks.docker.Compose;
import io.archsim.benchmarks.docker.FakeDocker;
import io.archsim.benchmarks.docker.ProcessResult;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A stack's containers' threads read through compose: the listing as a script the
 * container's shell reads, its quotes intact.
 */
class ThreadProbeTests {

	private static final Path FILE = Path.of("benchmarks", "compose.yaml");

	private static final String LISTING = "77\n/proc/1/task/1/schedstat:2000000 500000 12\n";

	@Test
	void read_aService_listsItsThreadsThroughTheShellsInput() {
		FakeDocker docker = new FakeDocker((command) -> FakeDocker.printing(LISTING));

		new ThreadProbe(Compose.of(docker, FILE, Map.of(), new Logs().log()), new Logs().log()).read(List.of("api"));

		assertThat(docker.commands()).last().asString().endsWith(" exec -T api sh -s");
		assertThat(docker.inputs()).last().isEqualTo(ThreadProbe.SCRIPT);
	}

	// a container that is not running, or whose shell cannot list its threads
	@Test
	void read_aServiceWhoseReadingFails_leavesItOutAndSaysWhy() {
		Logs logs = new Logs();
		FakeDocker docker = new FakeDocker((command) -> new ProcessResult(1, "", "service \"api\" is not running"));

		Map<String, ThreadSnapshot> read = new ThreadProbe(Compose.of(docker, FILE, Map.of(), logs.log()), logs.log())
			.read(List.of("api"));

		assertThat(read).isEmpty();
		assertThat(logs.text().lines())
			.containsExactly("[12:34:56] no thread counters for api: service \"api\" is not running");
	}

	// grep exits 2 when a thread ends between the shell's listing and grep's reading; the
	// other threads are whole
	@Test
	void read_aListingThatExitedWithTwo_keepsItsThreads() {
		FakeDocker docker = new FakeDocker((command) -> new ProcessResult(2, LISTING, ""));

		Map<String, ThreadSnapshot> read = new ThreadProbe(Compose.of(docker, FILE, Map.of(), new Logs().log()),
				new Logs().log())
			.read(List.of("api"));

		assertThat(read).hasEntrySatisfying("api", (snapshot) -> assertThat(snapshot.threads()).containsOnlyKeys("1"));
	}

}
