package io.archsim.benchmarks.probes;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A container's threads at one moment: each one's scheduler counters so far, from
 * {@code /proc/<pid>/task/<tid>/schedstat}, by its id.
 *
 * @param threads each thread's counters, by its id, in the listing's order
 */
public record ThreadSnapshot(Map<String, Counts> threads) {

	/**
	 * One thread's line: {@code /proc/<pid>/task/<tid>/schedstat:<run> <wait> <runs>}.
	 */
	private static final Pattern LINE = Pattern
		.compile("/proc/(?<pid>\\d+)/task/(?<tid>\\d+)/schedstat:(?<run>\\d+) (?<wait>\\d+) (?<runs>\\d+)");

	/**
	 * Copies the threads, keeping their order.
	 */
	public ThreadSnapshot {
		threads = Collections.unmodifiableMap(new LinkedHashMap<>(threads));
	}

	/**
	 * The threads {@link ThreadProbe#SCRIPT} listed: the reading's own pid first, then a
	 * line per thread. The reading's own process is left out, and so is a line it could
	 * not read whole.
	 * @param listed what the script printed
	 * @return the snapshot; no threads when nothing was listed
	 */
	public static ThreadSnapshot of(String listed) {
		List<String> lines = listed.lines().map(String::strip).filter((line) -> !line.isEmpty()).toList();
		if (lines.isEmpty()) {
			return new ThreadSnapshot(Map.of());
		}
		String reader = lines.getFirst();
		Map<String, Counts> threads = new LinkedHashMap<>();
		for (String line : lines.subList(1, lines.size())) {
			Matcher thread = LINE.matcher(line);
			if (thread.matches() && !thread.group("pid").equals(reader)) {
				threads.put(thread.group("tid"), new Counts(Long.parseLong(thread.group("run")),
						Long.parseLong(thread.group("wait")), Long.parseLong(thread.group("runs"))));
			}
		}
		return new ThreadSnapshot(threads);
	}

	/**
	 * A thread's scheduler counters so far.
	 *
	 * @param runNs its time on a CPU, in nanoseconds
	 * @param waitNs its time ready to run, waiting on a run queue for a CPU
	 * @param runs how many times it was given a CPU
	 */
	public record Counts(long runNs, long waitNs, long runs) {

		/**
		 * Whether a later reading of the same thread id can be the same thread: none of
		 * its counters fell.
		 * @param later the later reading
		 * @return {@code false} for a new thread under an id used again
		 */
		public boolean canPrecede(Counts later) {
			return later.runNs() >= this.runNs && later.waitNs() >= this.waitNs && later.runs() >= this.runs;
		}

	}

}
