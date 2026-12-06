package io.archsim.engine.sweep;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import io.archsim.model.document.Objectives;
import io.archsim.model.text.PythonFormat;

/**
 * A load sweep's breaking point, read from its curve (ADR-0119): its knee, the highest
 * load that meets every objective, interpolated between the last step that meets them and
 * the first that does not ({@link Knee}); and its saturation, where the design stops
 * keeping up (successful throughput below 95% of the offered load) or its tail latency
 * jumps (a p95 at least 4 times the lightest step's and twice the previous step's, and 5
 * ms above the lightest), reported at the throughput it plateaus at. The same rules as
 * the web app's breaking-point finder, held to the cases the engine writes for it.
 *
 * @param rows the completed steps, from the lightest load
 * @param knee the highest load that meets the objectives; {@code null} when no step
 * completed
 * @param saturation where the design stops keeping up, if any step shows it
 * @param maxWithinSlo the heaviest step that meets the objectives, with every lighter
 * one; none when the lightest misses them
 * @param saturatedAt the part the saturation's step (or else the heaviest step) found the
 * bottleneck, if any
 * @param verdict the breaking point in words
 */
public record SweepAnalysis(List<SweepRow> rows, @Nullable Knee knee, @Nullable Saturation saturation,
		@Nullable SweepRow maxWithinSlo, @Nullable String saturatedAt, String verdict) {

	/** Below this share of the offered load, a step does not keep up. */
	private static final double KEEPS_UP = 0.95;

	/** A jump's p95 is at least this many times the lightest step's. */
	private static final int TIMES_THE_LIGHTEST = 4;

	/** A jump's p95 is at least this many times the previous step's. */
	private static final int TIMES_THE_PREVIOUS = 2;

	/** A jump's p95 is at least this many milliseconds above the lightest step's. */
	private static final int MS_ABOVE_THE_LIGHTEST = 5;

	/** Added before a load is floored, so that halves round up. */
	private static final double HALF = 0.5;

	/**
	 * Copies the rows.
	 */
	public SweepAnalysis {
		rows = List.copyOf(rows);
	}

	/**
	 * Reads a sweep's curve.
	 * @param steps the steps, in any order; those not completed are left out
	 * @param objectives the design's objectives
	 * @return the breaking point
	 */
	public static SweepAnalysis of(List<SweepRow> steps, Objectives objectives) {
		List<SweepRow> rows = steps.stream()
			.filter((row) -> row.throughput() != null)
			.sorted(Comparator.comparingDouble(SweepRow::rps))
			.toList();
		if (rows.isEmpty()) {
			return new SweepAnalysis(rows, null, null, null, null, "No completed steps yet.");
		}
		Knee knee = Knee.of(rows, objectives);
		Saturated saturated = saturated(rows);
		Saturation saturation = (saturated != null) ? saturated.saturation() : null;
		int withinSlo = withinSlo(rows, objectives);
		SweepRow maxWithinSlo = (withinSlo > 0) ? rows.get(withinSlo - 1) : null;
		String saturatedAt = ((saturated != null) ? saturated.row() : rows.getLast()).bottleneck();
		String verdict;
		if (knee.bound() == Knee.Bound.BELOW) {
			verdict = missesAtTheLightest(rows.getFirst());
		}
		else if (knee.bound() == Knee.Bound.ABOVE && saturation == null) {
			verdict = holdsWithoutSaturating(rows.getLast(), withoutAResultAbove(steps, rows.getLast()));
		}
		else {
			verdict = holdsUntil(knee, rows.getLast(), saturation, saturatedAt);
		}
		return new SweepAnalysis(rows, knee, saturation, maxWithinSlo, saturatedAt, verdict);
	}

	/** The first step that does not keep up or whose latency jumps, if any. */
	private static @Nullable Saturated saturated(List<SweepRow> rows) {
		Double lightest = rows.stream().map(SweepRow::p95).filter(Objects::nonNull).findFirst().orElse(null);
		double plateau = 0;
		for (int i = 0; i < rows.size(); i++) {
			SweepRow row = rows.get(i);
			plateau = Math.max(plateau, Objects.requireNonNullElse(row.throughput(), 0.0));
			if (fallsBehind(row)) {
				return new Saturated(row, new Saturation(plateau, row.rps(), SaturationReason.THROUGHPUT));
			}
			Double previous = (i > 0) ? rows.get(i - 1).p95() : null;
			if (climbsSharply(row.p95(), lightest, previous)) {
				return new Saturated(row, new Saturation(plateau, row.rps(), SaturationReason.LATENCY));
			}
		}
		return null;
	}

	/** Whether the step's successful throughput is below 95% of its offered load. */
	private static boolean fallsBehind(SweepRow row) {
		Double measured = row.offered();
		double offered = (measured != null && measured != 0) ? measured : row.rps();
		double throughput = Objects.requireNonNullElse(row.throughput(), 0.0);
		return offered > 0 && throughput < KEEPS_UP * offered;
	}

	private static boolean climbsSharply(@Nullable Double p95, @Nullable Double lightest, @Nullable Double previous) {
		if (p95 == null || lightest == null || previous == null) {
			return false;
		}
		return p95 >= TIMES_THE_LIGHTEST * lightest && p95 >= TIMES_THE_PREVIOUS * previous
				&& p95 - lightest >= MS_ABOVE_THE_LIGHTEST;
	}

	/** How many steps, from the lightest, meet the objectives one after another. */
	private static int withinSlo(List<SweepRow> rows, Objectives objectives) {
		int within = 0;
		while (within < rows.size() && Boolean.TRUE.equals(rows.get(within).meets(objectives))) {
			within++;
		}
		return within;
	}

	private static String missesAtTheLightest(SweepRow lightest) {
		return "Misses the objectives already at " + rps(lightest.rps()) + " req/s, the lightest step.";
	}

	// with no result above the heaviest step that completed, nothing says how the design
	// would have fared there, so the verdict claims no headroom
	private static String holdsWithoutSaturating(SweepRow heaviest, long withoutAResult) {
		String holds = "Holds " + rps(heaviest.rps()) + " req/s within the objectives";
		if (withoutAResult == 1) {
			return holds + "; the step above it has no result.";
		}
		if (withoutAResult > 1) {
			return holds + "; the " + withoutAResult + " steps above it have no result.";
		}
		return holds + " with no sign of saturation. Try a higher range to find the limit.";
	}

	// how many steps heavier than the heaviest that completed have no result, as one that
	// failed or is still running has none
	private static long withoutAResultAbove(List<SweepRow> steps, SweepRow heaviest) {
		return steps.stream().filter((row) -> row.throughput() == null && row.rps() > heaviest.rps()).count();
	}

	/**
	 * The verdict of a sweep whose knee lies within it, or that saturates.
	 * @param knee the knee
	 * @param heaviest the heaviest step, which meets the objectives when the knee is
	 * above the sweep
	 * @param saturation the saturation, if any
	 * @param saturatedAt the part that saturates, if any, named where it does
	 * @return the verdict
	 */
	private static String holdsUntil(Knee knee, SweepRow heaviest, @Nullable Saturation saturation,
			@Nullable String saturatedAt) {
		Double kneeRps = knee.rps();
		StringBuilder verdict = new StringBuilder("Holds ");
		verdict.append((kneeRps != null) ? "about " + rps(kneeRps) : rps(heaviest.rps()));
		verdict.append(" req/s within the objectives");
		if (saturation != null) {
			verdict.append("; ").append(saturation.what()).append(" at about ").append(rps(saturation.rps()));
			verdict.append(" req/s");
			if (saturatedAt != null && !saturatedAt.isEmpty()) {
				verdict.append(" at ").append(saturatedAt);
			}
		}
		return verdict.append('.').toString();
	}

	/** A load as a verdict writes it: whole, halves up, with separators. */
	private static String rps(double rps) {
		return PythonFormat.format((long) Math.floor(rps + HALF), ",");
	}

	/**
	 * The step where a sweep saturates, which another step may share the load of, and its
	 * saturation.
	 *
	 * @param row the step
	 * @param saturation its saturation
	 */
	private record Saturated(SweepRow row, Saturation saturation) {
	}

}
