package io.archsim.model.document;

import org.jspecify.annotations.Nullable;

import io.archsim.model.codec.Default;
import io.archsim.model.codec.Description;
import io.archsim.model.codec.Ge;
import io.archsim.model.codec.Gt;
import io.archsim.model.codec.Le;
import io.archsim.model.codec.Matches;
import io.archsim.model.codec.MaxLength;
import io.archsim.model.codec.MinLength;

/**
 * A fault injected during the run (a chaos experiment): an outage refuses every call to a
 * node, a slowdown multiplies its service times, and latency adds to every traversal of
 * an edge.
 *
 * @param id unique among the workload's faults
 * @param kind what the fault does
 * @param target a node id (outage, slowdown) or an edge id (latency)
 * @param startS when it starts, in simulated seconds
 * @param durationS how long it lasts, in seconds
 * @param factor slowdown: the service-time multiplier
 * @param extraMs latency: the one-way latency added, in milliseconds
 * @param label the display name
 */
@Description("""
		A fault injected during the run (chaos experiment).

		* ``outage``   - the target node rejects every request arriving in the window ("outage").
		* ``slowdown`` - service times sampled at the target node are multiplied by ``factor``.
		* ``latency``  - each traversal of the target edge gets ``extraMs`` added (one way).""")
public record Fault(@Matches(Patterns.ID) String id, FaultKind kind,
		@Description(Descriptions.FAULT_TARGET) @MinLength(1) @MaxLength(64) String target,
		@Description(Descriptions.FAULT_START_S) @Ge(0) @Le(3600) double startS,
		@Description(Descriptions.FAULT_DURATION_S) @Gt(0) @Le(3600) double durationS,
		@Default("4.0") @Description(Descriptions.FAULT_SLOWDOWN_FACTOR) @Ge(1) @Le(100) double factor,
		@Default("200.0") @Description(Descriptions.FAULT_EXTRA_MS) @Ge(0) @Le(60_000) double extraMs,
		@MaxLength(120) @Nullable String label) {

	/**
	 * Whether the fault is on at a moment of the run.
	 * @param seconds the moment, in simulated seconds
	 * @return {@code true} from its start until just before its end
	 */
	public boolean active(double seconds) {
		return this.startS <= seconds && seconds < this.startS + this.durationS;
	}

	/**
	 * Whether the fault is on at some moment of a span of the run.
	 * @param from the span's start, in simulated seconds
	 * @param to its end, in simulated seconds, itself not in the span
	 * @return {@code true} when the span and the fault's window share a moment
	 */
	public boolean overlaps(double from, double to) {
		return this.startS < to && from < this.startS + this.durationS;
	}
}
