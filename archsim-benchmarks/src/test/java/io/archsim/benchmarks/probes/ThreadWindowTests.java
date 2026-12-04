package io.archsim.benchmarks.probes;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a container's threads did between two snapshots, as the window writes it.
 */
class ThreadWindowTests {

	private static final ThreadSnapshot.Counts START = new ThreadSnapshot.Counts(1_000_000, 250_000, 10);

	// counted from the first snapshot, in milliseconds
	@Test
	void of_aThreadInBothSnapshots_countsWhatItDidBetween() {
		ThreadSnapshot before = new ThreadSnapshot(Map.of("1", START));
		ThreadSnapshot after = new ThreadSnapshot(Map.of("1", new ThreadSnapshot.Counts(4_500_000, 1_250_000, 30)));

		assertThat(ThreadWindow.of(before, after))
			.hasToString("{\"count\":1,\"started\":0,\"ended\":0,\"runMs\":3.5,\"waitMs\":1.0,\"runs\":20}");
	}

	// a thread that started between the snapshots counts from its start
	@Test
	void of_aThreadThatStartedBetween_countsAllItDid() {
		ThreadSnapshot before = new ThreadSnapshot(Map.of("1", START));
		ThreadSnapshot after = new ThreadSnapshot(Map.of("1", START, "2", new ThreadSnapshot.Counts(2_000_000, 0, 5)));

		assertThat(ThreadWindow.of(before, after))
			.hasToString("{\"count\":2,\"started\":1,\"ended\":0,\"runMs\":2.0,\"waitMs\":0.0,\"runs\":5}");
	}

	// a thread that ended between them takes what it did with it: only the count is kept
	@Test
	void of_aThreadThatEndedBetween_isCountedAsEnded() {
		ThreadSnapshot before = new ThreadSnapshot(Map.of("1", START, "2", START));
		ThreadSnapshot after = new ThreadSnapshot(Map.of("1", START));

		assertThat(ThreadWindow.of(before, after))
			.hasToString("{\"count\":1,\"started\":0,\"ended\":1,\"runMs\":0.0,\"waitMs\":0.0,\"runs\":0}");
	}

	// a thread id used again by a new thread: its runs start again below the first
	// snapshot's, so it counts from its start
	@Test
	void of_aThreadIdUsedAgain_countsTheNewThreadFromItsStart() {
		ThreadSnapshot before = new ThreadSnapshot(Map.of("1", START));
		ThreadSnapshot after = new ThreadSnapshot(Map.of("1", new ThreadSnapshot.Counts(500_000, 100_000, 3)));

		assertThat(ThreadWindow.of(before, after))
			.hasToString("{\"count\":1,\"started\":1,\"ended\":1,\"runMs\":0.5,\"waitMs\":0.1,\"runs\":3}");
	}

	// a new thread under an old id with more runs but less time, as a service that
	// restarted in the repeat can leave: any counter below the first snapshot's makes it
	// a new thread
	@Test
	void of_aThreadIdUsedAgainWithMoreRuns_countsTheNewThreadFromItsStart() {
		ThreadSnapshot before = new ThreadSnapshot(Map.of("1", START));
		ThreadSnapshot after = new ThreadSnapshot(Map.of("1", new ThreadSnapshot.Counts(800_000, 300_000, 12)));

		assertThat(ThreadWindow.of(before, after))
			.hasToString("{\"count\":1,\"started\":1,\"ended\":1,\"runMs\":0.8,\"waitMs\":0.3,\"runs\":12}");
	}

	// a service read only once has no window
	@Test
	void byService_aServiceReadOnce_leavesItOut() {
		Map<String, ThreadSnapshot> before = Map.of("api", new ThreadSnapshot(Map.of("1", START)), "postgres",
				new ThreadSnapshot(Map.of("1", START)));
		Map<String, ThreadSnapshot> after = Map.of("postgres", new ThreadSnapshot(Map.of("1", START)));

		assertThat(ThreadWindow.byService(before, after).propertyNames()).containsExactly("postgres");
	}

}
