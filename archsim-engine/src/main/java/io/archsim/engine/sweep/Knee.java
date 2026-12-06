package io.archsim.engine.sweep;

import java.util.Comparator;
import java.util.List;

import org.jspecify.annotations.Nullable;

import io.archsim.engine.slo.Better;
import io.archsim.engine.slo.Objective;
import io.archsim.engine.slo.SloCheck;
import io.archsim.model.codec.JsonEnum;
import io.archsim.model.document.Objectives;

/**
 * A sweep's knee (ADR-0119): the highest load that meets the objectives, interpolated
 * between the last step that meets them, with every lighter step, and the first that does
 * not, linear in each objective that step misses (its p95, its p99, its availability and,
 * with a queue, its messages' age: those a run's verdict judges, but its throughput,
 * ADR-0137), at the lowest of those crossings. It lies below the sweep when the lightest
 * step misses the objectives, and above it when every step meets them. /accuracy reads
 * its measured and predicted knees the same way.
 *
 * @param rps the knee's load, in requests per second; {@code null} below or above the
 * sweep
 * @param bound how the knee was found
 * @param met the load of the last step that met the objectives, with every lighter one
 * (above the sweep, its heaviest step); {@code null} below the sweep
 * @param missed the load of the first step that missed them; {@code null} above the sweep
 */
public record Knee(@Nullable Double rps, Bound bound, @Nullable Double met, @Nullable Double missed) {

	/** The share a step that lacks one is read as: no request served. */
	private static final double NONE_SERVED = 0.0;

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
			return new Knee(lowestCrossing(last, row, objectives), Bound.INTERPOLATED, last.rps(), row.rps());
		}
		return new Knee(null, Bound.ABOVE, rows.getLast().rps(), null);
	}

	// the lowest load at which an objective the missed step misses is crossed
	private static double lowestCrossing(SweepRow met, SweepRow missed, Objectives objectives) {
		List<SloCheck> before = met.checks(objectives);
		return missed.checks(objectives)
			.stream()
			.filter(Knee::misses)
			.mapToDouble((check) -> crossing(met, missed, figure(before, check.key()), check))
			.min()
			.orElse(met.rps());
	}

	// whether the missed step misses an objective, as its crossing reads it: a latency or
	// an age it lacks always does, and a share it lacks reads as no request served
	private static boolean misses(SloCheck check) {
		if (check.actual() != null) {
			return Boolean.FALSE.equals(check.pass());
		}
		return check.better() == Better.LOWER || NONE_SERVED < check.target();
	}

	// where the missed step's objective is crossed, linear between the steps, from the
	// figure the step that met it had
	private static double crossing(SweepRow met, SweepRow missed, @Nullable Double from, SloCheck check) {
		return (check.better() == Better.LOWER) ? rising(met, missed, from, check) : falling(met, missed, from, check);
	}

	// where a figure that rose past its target crosses it; the step that met it where the
	// other's figure is unknown or no higher
	private static double rising(SweepRow met, SweepRow missed, @Nullable Double from, SloCheck check) {
		Double to = check.actual();
		if (from == null || to == null || to <= from) {
			return met.rps();
		}
		return between(met, missed, check.target() - from, to - from);
	}

	// where a share that fell below its target crosses it, none read as no request
	// served; the step that met it where the other's is no lower
	private static double falling(SweepRow met, SweepRow missed, @Nullable Double from, SloCheck check) {
		Double actual = check.actual();
		double to = (actual != null) ? actual : NONE_SERVED;
		if (from == null || from <= to) {
			return met.rps();
		}
		return between(met, missed, from - check.target(), from - to);
	}

	// a step's figure for an objective; none when the objective does not judge it
	private static @Nullable Double figure(List<SloCheck> checks, Objective key) {
		return checks.stream().filter((check) -> check.key() == key).findFirst().map(SloCheck::actual).orElse(null);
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
