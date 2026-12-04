package io.archsim.benchmarks.probes;

import java.util.Map;

import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.numeric.PythonRound;

/**
 * What a container's threads did between two snapshots: their time on a CPU, their time
 * waiting for one, and their runs. A thread that started between the snapshots counts
 * from its start; one that ended between them takes what it did with it, and only the
 * count of those is kept. A thread id whose counters fell belongs to a new thread.
 */
public final class ThreadWindow {

	private static final double NANOSECONDS_PER_MS = 1_000_000;

	private static final int DECIMALS = 3;

	private static final ThreadSnapshot.Counts NONE = new ThreadSnapshot.Counts(0, 0, 0);

	private ThreadWindow() {
	}

	/**
	 * What each service's threads did between two readings.
	 * @param before the first readings, by service
	 * @param after the second
	 * @return each service read both times, in the first readings' order
	 */
	public static ObjectNode byService(Map<String, ThreadSnapshot> before, Map<String, ThreadSnapshot> after) {
		ObjectNode window = JsonNodeFactory.instance.objectNode();
		before.forEach((service, first) -> {
			ThreadSnapshot second = after.get(service);
			if (second != null) {
				window.set(service, of(first, second));
			}
		});
		return window;
	}

	/**
	 * What a container's threads did between two snapshots.
	 * @param before the first
	 * @param after the second
	 * @return {@code count} (the threads in the second), {@code started}, {@code ended},
	 * {@code runMs}, {@code waitMs} and {@code runs}
	 */
	public static ObjectNode of(ThreadSnapshot before, ThreadSnapshot after) {
		Map<String, ThreadSnapshot.Counts> first = before.threads();
		long started = 0;
		long ended = first.keySet().stream().filter((id) -> !after.threads().containsKey(id)).count();
		ThreadSnapshot.Counts total = NONE;
		for (Map.Entry<String, ThreadSnapshot.Counts> thread : after.threads().entrySet()) {
			ThreadSnapshot.Counts now = thread.getValue();
			ThreadSnapshot.Counts then = first.getOrDefault(thread.getKey(), NONE);
			if (!first.containsKey(thread.getKey()) || !then.canPrecede(now)) {
				// new, or a new thread under an id used again
				started++;
				ended += first.containsKey(thread.getKey()) ? 1 : 0;
				then = NONE;
			}
			total = new ThreadSnapshot.Counts(total.runNs() + now.runNs() - then.runNs(),
					total.waitNs() + now.waitNs() - then.waitNs(), total.runs() + now.runs() - then.runs());
		}
		return JsonNodeFactory.instance.objectNode()
			.put("count", (long) after.threads().size())
			.put("started", started)
			.put("ended", ended)
			.put("runMs", milliseconds(total.runNs()))
			.put("waitMs", milliseconds(total.waitNs()))
			.put("runs", total.runs());
	}

	private static double milliseconds(long nanoseconds) {
		return PythonRound.round(nanoseconds / NANOSECONDS_PER_MS, DECIMALS);
	}

}
