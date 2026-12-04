package io.archsim.benchmarks.campaign;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import io.archsim.benchmarks.docker.FakeDocker;
import io.archsim.benchmarks.docker.ProcessResult;

/**
 * A stack's threads as a test plays them: each service's one thread has run 2 ms more,
 * waited 0.5 ms more and run 10 times more at each reading, and each reading costs the
 * service's container 3 s of CPU.
 */
final class FakeThreads {

	/** The CPU, in microseconds, each reading of a container's threads costs it. */
	static final long READING_USEC = 3_000_000;

	private final Map<String, AtomicInteger> reads = new ConcurrentHashMap<>();

	/**
	 * What a reading of a service's threads prints: its own pid, the service's thread,
	 * then its own process's.
	 * @param command the {@code docker compose exec} that reads them
	 * @return the listing
	 */
	ProcessResult listing(String command) {
		String service = command.substring(command.indexOf(" -T ") + " -T ".length()).split(" ", -1)[0];
		long counted = reads(service).incrementAndGet();
		return FakeDocker.printing("4242\n/proc/1/task/1/schedstat:" + counted * 2_000_000 + " " + counted * 500_000
				+ " " + counted * 10 + "\n/proc/4242/task/4242/schedstat:900000 1000 3\n");
	}

	/**
	 * The CPU the readings so far have cost the container a cgroup reading reads.
	 * @param command the {@code docker exec} that reads its cgroup
	 * @return their CPU, in microseconds
	 */
	long readingsUsec(String command) {
		return this.reads.entrySet()
			.stream()
			.filter((serviceReads) -> command.contains(" id-" + serviceReads.getKey() + " "))
			.mapToLong((serviceReads) -> serviceReads.getValue().get() * READING_USEC)
			.sum();
	}

	private AtomicInteger reads(String service) {
		return this.reads.computeIfAbsent(service, (ignored) -> new AtomicInteger());
	}

}
