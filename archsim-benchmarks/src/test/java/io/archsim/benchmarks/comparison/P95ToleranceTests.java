package io.archsim.benchmarks.comparison;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.node.JsonNodeFactory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterion 2's tolerance for a predicted p95: within a factor of two of the measured
 * one, or within 3 ms of it, whichever is wider.
 */
class P95ToleranceTests {

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	// a factor of two either way: a prediction too low fails as surely as one too high
	@ParameterizedTest(name = "{0} ms measured, {1} predicted: {2}")
	@CsvSource({ "10.0, 19.9, true", "10.0, 20.1, false", "10.0, 5.1, true", "10.0, 4.9, false", "100.0, 0.5, false" })
	void within_aFactorOfTwoEitherWay_isWithin(double measured, double predicted, boolean within) {
		boolean judged = P95Tolerance.within(NODES.numberNode(measured), NODES.numberNode(predicted));

		assertThat(judged).isEqualTo(within);
	}

	// a factor of 3.6 at 4 ms is only 2.9 ms below
	@ParameterizedTest(name = "{0} ms measured, {1} predicted: {2}")
	@CsvSource({ "1.0, 3.9, true", "1.0, 4.1, false", "4.0, 1.1, true", "2.0, 0.0, true" })
	void within_threeMillisecondsWhereAFactorIsTooStrict_isWithin(double measured, double predicted, boolean within) {
		boolean judged = P95Tolerance.within(NODES.numberNode(measured), NODES.numberNode(predicted));

		assertThat(judged).isEqualTo(within);
	}

	@Test
	void within_withoutAMeasuredP95_isNotWithin() {
		assertThat(P95Tolerance.within(NODES.nullNode(), NODES.numberNode(1.0))).isFalse();
	}

	@Test
	void within_withoutAPredictedP95_isNotWithin() {
		assertThat(P95Tolerance.within(NODES.numberNode(1.0), NODES.nullNode())).isFalse();
	}

	@ParameterizedTest(name = "{0} ms measured, {1} predicted: x{2}")
	@CsvSource({ "10.0, 20.0, 2.0", "10.0, 5.0, 2.0", "10.0, 10.0, 1.0", "0.0, 0.0, 1.0", "10.0, 0.0, Infinity",
			"0.0, 10.0, Infinity" })
	void factor_eitherWay_isTheSameFactor(double measured, double predicted, double factor) {
		double judged = P95Tolerance.factor(measured, predicted);

		assertThat(judged).isEqualTo(factor);
	}

}
