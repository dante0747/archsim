package io.archsim.benchmarks.probes;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import io.archsim.benchmarks.HarnessLog;
import io.archsim.benchmarks.docker.Compose;
import io.archsim.benchmarks.docker.ProcessResult;

/**
 * How long a stack's containers' threads waited for a CPU: each thread's scheduler
 * counters, read through {@code docker compose exec} with no change to the container
 * (ADR-0132). A runtime's own queue (Node.js's event loop, Go's goroutines) waits out of
 * the kernel's sight, so only its threads' waits show.
 */
public final class ThreadProbe {

	/**
	 * Read by the container's shell from its input, so that no quote passes through a
	 * command line: prints the shell's pid, then becomes a {@code grep} that lists every
	 * thread's {@code schedstat}, its path before it. The pid stays the reading's, so its
	 * own lines can be left out.
	 */
	static final String SCRIPT = "echo \"$$\"\nexec grep -sH . /proc/[0-9]*/task/*/schedstat\n";

	private final Compose compose;

	private final HarnessLog log;

	/**
	 * The probe of a stack's containers.
	 * @param compose the stack's compose
	 * @param log the log, which says why a reading failed
	 */
	public ThreadProbe(Compose compose, HarnessLog log) {
		this.compose = compose;
		this.log = log;
	}

	/**
	 * Each container's threads now.
	 * @param services the stack's services, by their compose names
	 * @return each one's snapshot, by service; a service whose threads could not be read
	 * is left out, and the log says why
	 */
	public Map<String, ThreadSnapshot> read(Collection<String> services) {
		Map<String, ThreadSnapshot> snapshots = new LinkedHashMap<>();
		for (String service : services) {
			// the exit status is not read: grep exits 2 when a thread ends between the
			// shell's listing and grep's reading, and the other threads' lines are whole
			ProcessResult listing = this.compose.withInput(SCRIPT, "exec", "-T", service, "sh", "-s");
			ThreadSnapshot snapshot = ThreadSnapshot.of(listing.output());
			if (snapshot.threads().isEmpty()) {
				this.log.line("no thread counters for " + service + ": " + Reasons.tail(listing.errors()));
				continue;
			}
			snapshots.put(service, snapshot);
		}
		return snapshots;
	}

}
