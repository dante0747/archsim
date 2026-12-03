package io.archsim.benchmarks.mechanism;

import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * A figure of a ladder's steps as a curve of the load: between two steps, linear in the
 * load or, for a latency, linear in its logarithm; nothing outside the steps.
 */
class LoadCurveTests {

	private static final List<JsonNode> ROWS = List.of(
			JsonText.read("{\"offeredRps\": 1000, \"measured\": {\"p95\": 2.0}, \"predicted\": {\"p95\": 1.0}}"),
			JsonText.read("{\"offeredRps\": 1500, \"measured\": {\"p95\": null}, \"predicted\": {\"p95\": 1.5}}"),
			JsonText.read("{\"offeredRps\": 2000, \"measured\": {\"p95\": 8.0}, \"predicted\": {\"p95\": 2.0}}"));

	// latency near a knee grows by factors: halfway from 2 ms to 8 ms is 4 ms
	@Test
	void logarithmicAt_aLoadBetweenTwoSteps_interpolatesTheLogarithm() {
		LoadCurve curve = LoadCurve.of(ROWS, (row) -> row.path("measured").path("p95"));

		assertThat(curve.logarithmicAt(1500)).hasValueCloseTo(4.0, within(1e-9));
	}

	@Test
	void linearAt_aLoadBetweenTwoSteps_interpolatesTheFigure() {
		LoadCurve curve = LoadCurve.of(ROWS, (row) -> row.path("measured").path("p95"));

		assertThat(curve.linearAt(1500)).hasValueCloseTo(5.0, within(1e-9));
	}

	@Test
	void linearAt_aLoadOnAStep_isThatStepsFigure() {
		LoadCurve curve = LoadCurve.of(ROWS, (row) -> row.path("measured").path("p95"));

		assertThat(curve.linearAt(2000)).hasValueCloseTo(8.0, within(1e-9));
	}

	@Test
	void linearAt_aLoadBelowTheFirstStep_isEmpty() {
		LoadCurve curve = LoadCurve.of(ROWS, (row) -> row.path("measured").path("p95"));

		assertThat(curve.linearAt(999)).isEmpty();
	}

	@Test
	void linearAt_aLoadAboveTheLastStep_isEmpty() {
		LoadCurve curve = LoadCurve.of(ROWS, (row) -> row.path("measured").path("p95"));

		assertThat(curve.linearAt(2001)).isEmpty();
	}

	@Test
	void of_anotherFigure_readsIt() {
		LoadCurve curve = LoadCurve.of(ROWS, (row) -> row.path("predicted").path("p95"));

		assertThat(curve.linearAt(1500)).hasValueCloseTo(1.5, within(1e-9));
	}

	// the knee search's step at 1,500 req/s is off the line between the ladder's: the
	// curve bends through it
	@Test
	void through_aComparisonWithKneeSearchSteps_passesThroughThem() {
		JsonNode comparison = JsonText.read("""
				{"rows": [{"offeredRps": 1000, "cores": 2.0}, {"offeredRps": 2000, "cores": 8.0}],
				 "kneeSearchRows": [{"offeredRps": 1500, "cores": 3.0}]}""");

		LoadCurve curve = LoadCurve.through(comparison, (row) -> row.path("cores"));

		assertThat(curve.linearAt(1250)).hasValueCloseTo(2.5, within(1e-9));
	}

	// no logarithm of zero: an idle container's cores are a figure, never a latency's
	@Test
	void logarithmicAt_betweenAZeroAndAFigure_isEmpty() {
		List<JsonNode> rows = List.of(JsonText.read("{\"offeredRps\": 1000, \"cores\": 0.0}"),
				JsonText.read("{\"offeredRps\": 2000, \"cores\": 0.4}"));

		LoadCurve curve = LoadCurve.of(rows, (row) -> row.path("cores"));

		assertThat(curve.logarithmicAt(1500)).isEmpty();
		assertThat(curve.linearAt(1500)).hasValueCloseTo(0.2, within(1e-9));
	}

}
