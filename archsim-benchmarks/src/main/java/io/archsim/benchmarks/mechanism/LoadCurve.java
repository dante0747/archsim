package io.archsim.benchmarks.mechanism;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;
import java.util.function.Function;

import tools.jackson.databind.JsonNode;

/**
 * A figure of a ladder's steps as a curve of the load: a step's own figure on a step,
 * between two steps either linear in the load (busy cores) or linear in the figure's
 * logarithm (a latency, which near a knee grows by factors rather than by milliseconds);
 * outside the steps there is none.
 */
final class LoadCurve {

	private final List<Point> points;

	private LoadCurve(List<Point> points) {
		this.points = List.copyOf(points);
	}

	/**
	 * The curve through a comparison's measured steps: its ladder's and its knee
	 * search's.
	 * @param comparison a run's comparison
	 * @param figure the figure of a step
	 * @return the curve through the steps whose figure is a number
	 */
	static LoadCurve through(JsonNode comparison, Function<JsonNode, JsonNode> figure) {
		List<JsonNode> rows = new ArrayList<>(comparison.path("rows").valueStream().toList());
		rows.addAll(comparison.path("kneeSearchRows").valueStream().toList());
		return of(rows, figure);
	}

	/**
	 * The curve through some rows.
	 * @param rows the rows, in any order, each with its {@code offeredRps}
	 * @param figure the figure of a row
	 * @return the curve through the rows whose figure is a number
	 */
	static LoadCurve of(List<JsonNode> rows, Function<JsonNode, JsonNode> figure) {
		return new LoadCurve(rows.stream()
			.filter((row) -> figure.apply(row).isNumber())
			.map((row) -> new Point(row.get("offeredRps").doubleValue(), figure.apply(row).doubleValue()))
			.sorted(Comparator.comparingDouble(Point::rate))
			.toList());
	}

	/**
	 * The figure at a load, linear in the load between the steps around it.
	 * @param rate the load
	 * @return the figure; empty below the first step or above the last
	 */
	OptionalDouble linearAt(double rate) {
		return at(rate, LoadCurve::linear);
	}

	/**
	 * The figure at a load, linear in its logarithm between the steps around it.
	 * @param rate the load
	 * @return the figure; empty below the first step or above the last, and between two
	 * steps one of whose figures is not positive
	 */
	OptionalDouble logarithmicAt(double rate) {
		return at(rate, LoadCurve::logarithmic);
	}

	private OptionalDouble at(double rate, Between between) {
		for (Point point : this.points) {
			if (point.rate() == rate) {
				return OptionalDouble.of(point.figure());
			}
		}
		for (int index = 1; index < this.points.size(); index++) {
			Point low = this.points.get(index - 1);
			Point high = this.points.get(index);
			if (low.rate() < rate && rate < high.rate()) {
				return between.figure(low, high, (rate - low.rate()) / (high.rate() - low.rate()));
			}
		}
		return OptionalDouble.empty();
	}

	private static OptionalDouble linear(Point low, Point high, double fraction) {
		return OptionalDouble.of(low.figure() + fraction * (high.figure() - low.figure()));
	}

	private static OptionalDouble logarithmic(Point low, Point high, double fraction) {
		if (low.figure() <= 0 || high.figure() <= 0) {
			return OptionalDouble.empty();
		}
		double logLow = StrictMath.log(low.figure());
		return OptionalDouble.of(StrictMath.exp(logLow + fraction * (StrictMath.log(high.figure()) - logLow)));
	}

	/**
	 * How a figure between two steps is read.
	 */
	@FunctionalInterface
	private interface Between {

		/**
		 * The figure between two steps.
		 * @param low the step below the load
		 * @param high the step above it
		 * @param fraction how far the load is from the lower step to the higher, 0 to 1
		 * @return the figure; empty when it cannot be read
		 */
		OptionalDouble figure(Point low, Point high, double fraction);

	}

	/**
	 * A step of the curve.
	 *
	 * @param rate the step's load
	 * @param figure its figure
	 */
	private record Point(double rate, double figure) {

	}

}
