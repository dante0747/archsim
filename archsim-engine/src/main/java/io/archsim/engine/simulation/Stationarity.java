package io.archsim.engine.simulation;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import io.archsim.engine.numeric.FloatSum;
import io.archsim.engine.numeric.PythonRound;
import io.archsim.engine.numeric.TrueDivision;
import io.archsim.engine.report.ReportNode;
import io.archsim.engine.report.ReportTimeseries;
import io.archsim.engine.report.RunReport;

/**
 * Whether a sampled run reached a steady state: the measured window's two halves must
 * agree on throughput and p95 latency, the run must keep up with its offered load, and no
 * part's queue, a message queue's backlog, or a replica or node count may still be
 * growing. A queue or a backlog also counts as growing when it rises by more than a small
 * queue wanders and its trend, carried to the end of the run the sample answers for,
 * would add more to the wait than its p95 may drift (ADR-0134): a part that receives 1%
 * more than it serves barely moves within a short sample behind a long warm-up, yet its
 * wait keeps growing to the end of the run.
 */
public final class Stationarity {

	/** A part's queue: the requests waiting for one of its workers or connections. */
	private static final String QUEUE = "queueMean";

	/**
	 * A message queue's backlog: the messages waiting for a consumer, which it also
	 * writes as its {@link #QUEUE}.
	 */
	private static final String BACKLOG = "lag";

	/** The counts of a part's instances that must not still be growing either. */
	private static final List<String> SCALING = List.of("replicas", "nodes");

	/** The part's series of what reaches it a second, whose wait a queue adds to. */
	private static final String ARRIVALS = "arrivalRps";

	/** The fewest buckets with a value a series needs to be judged. */
	private static final int FEWEST_BUCKETS = 4;

	/**
	 * A series grows when its second half is above its first half times this, plus
	 * {@link #GROWTH_ABOVE}.
	 */
	private static final double GROWTH = 1.2;

	/**
	 * What a growing series' second half is above its first half times {@link #GROWTH}:
	 * how far a small queue wanders between the halves without growing.
	 */
	private static final double GROWTH_ABOVE = 0.5;

	/** Stands in for a zero divisor. */
	private static final double TINY = 1e-9;

	/** The decimals the drifts are rounded to. */
	private static final int DECIMALS = 4;

	/** Converts a wait in seconds to milliseconds. */
	private static final double MS_PER_SECOND = 1000.0;

	private Stationarity() {
	}

	/**
	 * Judges a sample for the run it answers for.
	 * @param report the sample's report
	 * @param runS the length of the run the sample answers for, in seconds from the run's
	 * start, its warm-up included: the sample's own, when it answers for nothing longer
	 * @return how far its halves agree, or why they cannot be judged
	 * @throws ArithmeticException when the report's buckets have no length, as the Python
	 * engine raises {@code ZeroDivisionError}
	 */
	public static SteadyState judge(RunReport report, double runS) {
		Window window = Window.of(report);
		ReportTimeseries series = report.timeseries();
		Halves throughput = window.halves(series.throughputRps());
		Halves offered = window.halves(series.offeredRps());
		Halves p95 = window.halves(series.latencyP95Ms());
		if (throughput == null || offered == null || p95 == null) {
			return new SteadyState.Unjudged("too few time buckets to judge");
		}
		double keepsUp = (throughput.first() + throughput.second())
				/ Math.max(offered.first() + offered.second(), TINY);
		RestOfRun rest = new RestOfRun(Math.max(0.0, runS - report.window().durationS()));
		return new SteadyState.Judged(throughput.drift(), PythonRound.round(keepsUp, DECIMALS), p95.drift(),
				growing(report.nodes(), window, rest, p95.mean()));
	}

	private static List<String> growing(List<ReportNode> nodes, Window window, RestOfRun rest, double requestP95Ms) {
		List<String> growing = new ArrayList<>();
		for (ReportNode node : nodes) {
			Waiting waiting = Waiting.of(node, requestP95Ms);
			if (waitsLonger(node, waiting, window, rest)) {
				growing.add(node.id() + "." + waiting.series());
			}
			for (String name : SCALING) {
				if (window.rises(node.series(name))) {
					growing.add(node.id() + "." + name);
				}
			}
		}
		return growing;
	}

	// what waits at a part grows by its halves, or by the wait its trend adds by the end
	private static boolean waitsLonger(ReportNode node, Waiting waiting, Window window, RestOfRun rest) {
		Halves queue = window.halves(node.series(waiting.series()));
		if (queue == null) {
			return false;
		}
		return queue.rises() || rest.addsWait(queue, window.halves(node.series(ARRIVALS)), waiting.p95Ms());
	}

	/**
	 * What waits at a part, and the p95 its wait is set against: a message queue's
	 * backlog and the p95 age of the messages it processed, or any other part's queue and
	 * the requests' p95 latency.
	 *
	 * @param series the series of what waits
	 * @param p95Ms the p95 its wait is set against, in milliseconds; {@code null} when
	 * the part has none, so its series is judged by its halves alone
	 */
	private record Waiting(String series, @Nullable Double p95Ms) {

		static Waiting of(ReportNode node, double requestP95Ms) {
			if (node.series(BACKLOG).isEmpty()) {
				return new Waiting(QUEUE, requestP95Ms);
			}
			return new Waiting(BACKLOG, node.summary().p95MessageAgeMs());
		}

	}

	/**
	 * The rest of the run a sample answers for, over which a queue's trend is carried.
	 *
	 * @param remainingS the run's seconds after the sample's end
	 */
	private record RestOfRun(double remainingS) {

		/**
		 * Whether a queue, rising beyond a small queue's wander as it did in the sample,
		 * would by the end of the run add more to the wait of each request or message
		 * than its p95 may drift.
		 * @param queue the queue's halves
		 * @param arrivals the halves of what reaches its part a second; {@code null} when
		 * the part has no such series, so nothing says how long its queue makes one wait
		 * @param p95Ms the p95 its wait is set against, in milliseconds; {@code null}
		 * when there is none
		 * @return whether its trend adds more to the wait than the p95 may drift
		 */
		boolean addsWait(Halves queue, @Nullable Halves arrivals, @Nullable Double p95Ms) {
			if (arrivals == null || p95Ms == null || !queue.risesBeyondWander()) {
				return false;
			}
			double addedWaitMs = queue.risePerS() * this.remainingS / Math.max(arrivals.mean(), TINY) * MS_PER_SECOND;
			return addedWaitMs > SteadyState.Judged.MAX_P95_DRIFT * p95Ms;
		}

	}

	/**
	 * The measured window's buckets.
	 *
	 * @param from the first bucket after the warm-up
	 * @param to the bucket after the last one, at least two after the first
	 * @param bucketS a bucket's length, in seconds
	 */
	private record Window(int from, int to, double bucketS) {

		static Window of(RunReport report) {
			double bucket = report.timeseries().bucketS();
			int from = (int) Math.ceil(TrueDivision.of(report.window().warmupS(), bucket));
			int to = (int) Math.floor(TrueDivision.of(report.window().durationS(), bucket));
			return new Window(from, Math.max(from + 2, to), bucket);
		}

		/**
		 * The means of a series' two halves in the window, its gaps left out.
		 * @param series the series
		 * @return the halves' means, or {@code null} when fewer than four buckets have a
		 * value
		 */
		@Nullable Halves halves(List<@Nullable Double> series) {
			int size = series.size();
			List<Double> values = series.subList(Math.clamp(this.from, 0, size), Math.clamp(this.to, 0, size))
				.stream()
				.filter(Objects::nonNull)
				.toList();
			if (values.size() < FEWEST_BUCKETS) {
				return null;
			}
			int half = values.size() / 2;
			List<Double> second = values.subList(half, values.size());
			// the gaps left out, the halves' middles are taken half the values apart
			return new Halves(sum(values.subList(0, half)) / half, sum(second) / second.size(),
					values.size() / 2.0 * this.bucketS);
		}

		/**
		 * Whether a series' second half is above its first by more than a steady series
		 * varies.
		 * @param series the series
		 * @return whether it is still growing; not when it has too few buckets to judge
		 */
		boolean rises(List<@Nullable Double> series) {
			Halves halves = halves(series);
			return halves != null && halves.rises();
		}

		private static double sum(List<Double> values) {
			return FloatSum.of(values.stream().mapToDouble(Double::doubleValue));
		}

	}

	/**
	 * The means of a series' two halves.
	 *
	 * @param first the first half's
	 * @param second the second half's
	 * @param apartS the seconds between the halves' middles
	 */
	private record Halves(double first, double second, double apartS) {

		/**
		 * How far the second half is from the first.
		 * @return the difference as a share of the first half's mean, to four decimals
		 */
		double drift() {
			return PythonRound.round(Math.abs(this.second - this.first) / Math.max(this.first, TINY), DECIMALS);
		}

		/**
		 * Whether the second half is above the first by more than a steady series varies.
		 * @return whether the series is still growing
		 */
		boolean rises() {
			return this.second > this.first * GROWTH + GROWTH_ABOVE;
		}

		/**
		 * Whether the second half is above the first by more than a small queue wanders.
		 * @return whether the rise can be a trend
		 */
		boolean risesBeyondWander() {
			return this.second - this.first > GROWTH_ABOVE;
		}

		/**
		 * How fast the series rose between the halves' middles.
		 * @return its rise a second
		 */
		double risePerS() {
			return (this.second - this.first) / this.apartS;
		}

		/**
		 * The mean of both halves: for a series of per-bucket p95s, the mean of the
		 * window's.
		 * @return their mean
		 */
		double mean() {
			return (this.first + this.second) / 2;
		}

	}

}
