package io.archsim.benchmarks.probes;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A container's threads at one moment, from what {@link ThreadProbe#SCRIPT} listed.
 */
class ThreadSnapshotTests {

	// each thread's time on a CPU, time waiting for one, and runs, by its id
	@Test
	void of_aListing_isEachThreadsCounters() {
		String listed = """
				77
				/proc/1/task/1/schedstat:2000000 500000 12
				/proc/1/task/9/schedstat:3000000 0 4
				""";

		assertThat(ThreadSnapshot.of(listed).threads()).containsExactly(
				Map.entry("1", new ThreadSnapshot.Counts(2_000_000, 500_000, 12)),
				Map.entry("9", new ThreadSnapshot.Counts(3_000_000, 0, 4)));
	}

	// the reading's own process, its pid printed first, is not the container's work
	@Test
	void of_theReadersOwnProcess_isLeftOut() {
		String listed = """
				77
				/proc/1/task/1/schedstat:2000000 500000 12
				/proc/77/task/77/schedstat:90000 1000 2
				""";

		assertThat(ThreadSnapshot.of(listed).threads()).containsOnlyKeys("1");
	}

	// a line cut short
	@Test
	void of_aLineItCannotRead_isSkipped() {
		String listed = """
				77
				/proc/1/task/1/schedstat:2000000 500000
				/proc/1/task/2/schedstat:1 2 3
				""";

		assertThat(ThreadSnapshot.of(listed).threads()).containsOnlyKeys("2");
	}

	@Test
	void of_nothingListed_hasNoThreads() {
		assertThat(ThreadSnapshot.of("").threads()).isEmpty();
	}

}
