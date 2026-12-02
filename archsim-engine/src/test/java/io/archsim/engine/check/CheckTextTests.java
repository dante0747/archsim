package io.archsim.engine.check;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.archsim.engine.slo.SloResult;
import io.archsim.model.document.Objectives;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A check's headline says how the breaking point moved only where the loads it writes
 * differ: a knee interpolated between a grid's steps (ADR-0119) moves by fractions of a
 * request a second that the headline does not write.
 */
class CheckTextTests {

	@Test
	void headline_kneesThatWriteAsOneLoad_sayNothingOfTheBreakingPoint() {
		String headline = CheckText.headline(measurement(538.4), measurement(538.2));

		assertThat(headline).doesNotContain("breaking point");
	}

	@Test
	void headline_kneesThatWriteAsTwoLoads_sayHowTheBreakingPointMoved() {
		String headline = CheckText.headline(measurement(263.0), measurement(538.0));

		assertThat(headline).contains("breaking point drops from 538 req/s to 263 req/s");
	}

	// a measurement swept on a grid in steps of 80 req/s, its knee given
	private static Measurement measurement(double knee) {
		return new Measurement("case", null, 90.0, null, 1.0, 400.0, 400.0, null,
				new Objectives(null, null, null, null, null), new SloResult(List.of(), null, 0, 0), "No objectives",
				null, "f", "1.6.4", new MeasuredConfidence(null, null, null), knee, "Holds the load.",
				List.of(100.0, 600.0), 80.0);
	}

}
