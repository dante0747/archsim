package io.archsim.engine.sweep;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import io.archsim.model.codec.JsonEnum;
import io.archsim.model.document.Objectives;

/**
 * A sweep's knee (ADR-0119): the highest load that meets the objectives, interpolated
 * between the last step that meets them, with every lighter step, and the first that does
 * not, linear in each objective that step misses (its p95, its p99, its success rate), at
 * the lowest of those crossings. It lies below the sweep when the lightest step misses
 * the objectives, and above it when every step meets them. /accuracy reads its measured
 * and predicted knees the same way.
 *
 * @param rps the knee's load, in requests per second; {@code null} below or above the
 * sweep
 * @param bound how the knee was found
 * @param met the load of the last step that met the objectives, with every lighter one
 * (above the sweep, its heaviest step); {@code null} below the sweep
 * @param missed the load of the first step that missed them; {@code null} above the sweep
 */
public record Knee(@Nullable Double rps, Bound bound, @Nullable Double met, @Nullable Double missed) {

	/**
	 * Checks the knee's loads against how it was found.
	 * @throws IllegalArgumentException when a load its bound needs is missing, or one it
	 * has none of is given
	 */
	public Knee {
		boolean fits = switch (bound) {
			case INTERPOLATED -> rps != null && met != null && missed != null;
			case BELOW -> rps == null && met == null && missed != null;
			case ABOVE -> rps == null && met != null && missed == null;
		};
		if (!fits) {
			throw new IllegalArgumentException(
					"a knee " + bound.json() + " has the load " + rps + ", met at " + met + ", missed at " + missed);
		}
	}

	/**
	 * A sweep's knee.
	 * @param steps the sweep's steps, in any order; those not completed are left out
	 * @param objectives the design's objectives
	 * @return the knee
	 * @throws IllegalArgumentException when no step completed
	 */
	public static Knee of(List<SweepRow> steps, Objectives objectives) {
		List<SweepRow> rows = steps.stream()
			.filter((row) -> row.throughput() != null)
			.sorted(Comparator.comparingDouble(SweepRow::rps))
			.toList();
		if (rows.isEmpty()) {
			throw new IllegalArgumentException("a knee is read from completed steps, and no step completed");
		}
		SweepRow last = null;
		for (SweepRow row : rows) {
			if (Boolean.TRUE.equals(row.meets(objectives))) {
				last = row;
				continue;
			}
			if (last == null) {
				return new Knee(null, Bound.BELOW, null, row.rps());
			}
			return new Knee(crossing(last, row, objectives), Bound.INTERPOLATED, last.rps(), row.rps());
		}
		return new Knee(null, Bound.ABOVE, rows.getLast().rps(), null);
	}

	// the lowest load at which an objective the missed step misses is crossed
	private static double crossing(SweepRow met, SweepRow missed, Objectives objectives) {
		List<Double> crossings = new ArrayList<>();
		Double p95 = objectives.latencyP95Ms();
		Double missedP95 = missed.p95();
		if (p95 != null && (missedP95 == null || missedP95 > p95)) {
			crossings.add(rising(met, missed, SweepRow::p95, p95));
		}
		Double p99 = objectives.latencyP99Ms();
		Double missedP99 = missed.p99();
		if (p99 != null && (missedP99 == null || missedP99 > p99)) {
			crossings.add(rising(met, missed, SweepRow::p99, p99));
		}
		Double availability = objectives.availability();
		if (availability != null && success(missed) < availability) {
			crossings.add(falling(met, missed, availability));
		}
		return crossings.stream().mapToDouble(Double::doubleValue).min().orElse(met.rps());
	}

	// where a latency that rose past its target crosses it, linear between the steps; the
	// step that met it where the other's latency is unknown or no higher
	private static double rising(SweepRow met, SweepRow missed, Function<SweepRow, @Nullable Double> latency,
			double target) {
		Double from = latency.apply(met);
		Double to = latency.apply(missed);
		if (from == null || to == null || to <= from) {
			return met.rps();
		}
		return between(met, missed, target - from, to - from);
	}

	// where the success rate that fell below its target crosses it, linear between the
	// steps; the step that met it where the other's is no lower
	private static double falling(SweepRow met, SweepRow missed, double target) {
		Double from = met.successRate();
		double to = success(missed);
		if (from == null || from <= to) {
			return met.rps();
		}
		return between(met, missed, from - target, from - to);
	}

	// a step's success rate, none read as no request succeeding
	private static double success(SweepRow row) {
		Double rate = row.successRate();
		return (rate != null) ? rate : 0.0;
	}

	// from + (to - from) * part / whole, multiplied before it is divided, as
	// /accuracy's knee is
	private static double between(SweepRow met, SweepRow missed, double part, double whole) {
		return met.rps() + (missed.rps() - met.rps()) * part / whole;
	}

	/**
	 * How a knee was found.
	 */
	public enum Bound implements JsonEnum {

		/**
		 * Between the last step that met the objectives and the first that missed them.
		 */
		INTERPOLATED("interpolated"),

		/** Below the sweep: its lightest step missed the objectives. */
		BELOW("below"),

		/** Above the sweep: every step met the objectives. */
		ABOVE("above");

		private final String json;

		Bound(String json) {
			this.json = json;
		}

		@Override
		public String json() {
			return this.json;
		}

	}

}
