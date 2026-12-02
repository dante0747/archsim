package io.archsim.engine.sweep;

/**
 * Where a sweep's design stops keeping up, and the throughput it reaches there
 * (ADR-0119).
 *
 * @param rps the highest successful throughput the sweep reached up to the step, in
 * requests per second: the design's plateau where it stops keeping up
 * @param step the load of the first step that does not keep up or whose latency jumps
 * @param reason why the design saturates there
 */
public record Saturation(double rps, double step, SaturationReason reason) {

	/** What happens there, in a verdict's words. */
	String what() {
		return (this.reason == SaturationReason.LATENCY) ? "latency climbs sharply" : "saturates";
	}

}
