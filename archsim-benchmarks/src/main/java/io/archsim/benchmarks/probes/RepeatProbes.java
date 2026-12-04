package io.archsim.benchmarks.probes;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.HarnessLog;
import io.archsim.benchmarks.docker.Compose;

/**
 * What a measured repeat reads around its load, outside its window: PostgreSQL's own time
 * (ADR-0131) and how long each container's threads waited for a CPU (ADR-0132). Their
 * readings cost the containers CPU, so a repeat takes them before it reads the
 * containers' CPU and after it reads it again. The threads are read inside PostgreSQL's
 * window, so that neither counts the other's own processes: PostgreSQL's probe forks a
 * backend for its {@code psql}, and the threads' reading is no PostgreSQL process.
 */
public final class RepeatProbes {

	private final PostgresProbe postgres;

	private final ThreadProbe threads;

	/**
	 * The probes of a stack.
	 * @param compose the stack's compose
	 * @param log the log, which says why a reading failed
	 */
	public RepeatProbes(Compose compose, HarnessLog log) {
		this.postgres = new PostgresProbe(compose, log);
		this.threads = new ThreadProbe(compose, log);
	}

	/**
	 * The first readings, before the repeat's load: PostgreSQL's statistics, cleared,
	 * then the threads.
	 * @param services the stack's services
	 * @return the readings, for {@link #end}
	 */
	public Readings begin(List<String> services) {
		PostgresSnapshot first = this.postgres.begin().orElse(null);
		return new Readings(first, this.threads.read(services));
	}

	/**
	 * What the repeat did, by the probes' second readings: the threads of the services
	 * read the first time, then PostgreSQL's statistics.
	 * @param before the first readings
	 * @return {@code postgres} when PostgreSQL's statistics were read both times, and
	 * {@code threads} when any service's were
	 */
	public ObjectNode end(Readings before) {
		ObjectNode fields = JsonNodeFactory.instance.objectNode();
		ObjectNode waits = ThreadWindow.byService(before.threads, this.threads.read(before.threads.keySet()));
		if (before.postgres != null) {
			this.postgres.end(before.postgres).ifPresent((window) -> fields.set("postgres", window));
		}
		if (!waits.isEmpty()) {
			fields.set("threads", waits);
		}
		return fields;
	}

	/**
	 * The probes' first readings, which only {@link RepeatProbes} reads.
	 */
	public static final class Readings {

		private final @Nullable PostgresSnapshot postgres;

		private final Map<String, ThreadSnapshot> threads;

		private Readings(@Nullable PostgresSnapshot postgres, Map<String, ThreadSnapshot> threads) {
			this.postgres = postgres;
			this.threads = Collections.unmodifiableMap(new LinkedHashMap<>(threads));
		}

	}

}
