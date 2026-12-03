package io.archsim.benchmarks.docker;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalLong;

import org.jspecify.annotations.Nullable;

/**
 * One container's cgroup v2 counters at one moment.
 *
 * @param seconds when, in seconds since the epoch: halfway through the read
 * @param usageUsec the CPU time it has used, in microseconds
 * @param workingSet its working set in bytes: {@code memory.current} less
 * {@code inactive_file}, the page cache the kernel would reclaim first, as Kubernetes and
 * cAdvisor count it
 * @param anon its anonymous memory in bytes (heaps and stacks): what its processes
 * allocated
 * @param cpuWaitUsec how long at least one of its runnable tasks waited for a CPU, in
 * microseconds ({@code cpu.pressure}'s {@code some} total): its run queue's delay
 * @param cpuStallUsec how long all of its non-idle tasks waited at once, none of them
 * running ({@code full} total)
 */
public record CgroupReading(double seconds, @Nullable Long usageUsec, @Nullable Long workingSet, @Nullable Long anon,
		@Nullable Long cpuWaitUsec, @Nullable Long cpuStallUsec) {

	/** The pressure line of the time at least one task waited. */
	private static final String SOME = "some";

	/** The pressure line of the time all non-idle tasks did. */
	private static final String FULL = "full";

	private static final String TOTAL = "total=";

	/**
	 * A reading from {@code cpu.stat}, {@code memory.stat}, {@code memory.current} and
	 * {@code cpu.pressure} one after another.
	 * @param seconds when it was read
	 * @param text the files' text; a kernel without pressure stall information has no
	 * {@code cpu.pressure}
	 * @return the reading; a counter the text does not hold is null
	 */
	public static CgroupReading of(double seconds, String text) {
		Map<String, Long> counters = counters(text);
		Long current = counters.get("current");
		Long workingSet = (current != null) ? Math.max(0, current - counters.getOrDefault("inactive_file", 0L)) : null;
		return new CgroupReading(seconds, counters.get("usage_usec"), workingSet, counters.get("anon"),
				counters.get(SOME), counters.get(FULL));
	}

	// every "key value" line, the first of each key; memory.current's bare number as
	// "current"; cpu.pressure's lines by their total
	private static Map<String, Long> counters(String text) {
		Map<String, Long> counters = new HashMap<>();
		for (String line : text.lines().toList()) {
			String[] parts = line.strip().split("\\s+", -1);
			if (parts.length == 2 && isDigits(parts[1])) {
				counters.putIfAbsent(parts[0], Long.parseLong(parts[1]));
			}
			else if (parts.length == 1 && isDigits(parts[0])) {
				counters.put("current", Long.parseLong(parts[0]));
			}
			else if (SOME.equals(parts[0]) || FULL.equals(parts[0])) {
				total(parts[parts.length - 1]).ifPresent((total) -> counters.putIfAbsent(parts[0], total));
			}
		}
		return counters;
	}

	// a pressure line's last field: total=730000
	private static OptionalLong total(String field) {
		String number = field.startsWith(TOTAL) ? field.substring(TOTAL.length()) : "";
		return isDigits(number) ? OptionalLong.of(Long.parseLong(number)) : OptionalLong.empty();
	}

	private static boolean isDigits(String text) {
		return !text.isEmpty() && text.chars().allMatch((character) -> character >= '0' && character <= '9');
	}

}
