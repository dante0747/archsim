package io.archsim.benchmarks.mechanism;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * The p95 at a half, three quarters and nine tenths of each side's own knee, within
 * criterion 2's tolerance: the curve's shape apart from where it bends.
 */
class LatencyShapeTests {

	// a half, three quarters and nine tenths of 1,000 measured and of 1,200 predicted
	@Test
	void of_aComparison_comparesThePercentilesAtEqualSharesOfEachKnee() {
		JsonNode shape = LatencyShape.of(JsonText.read(Comparisons.JAVA_MIXED_LIKE));

		JsonNode shares = shape.get("shares");
		assertThat(shares.valueStream().map((share) -> share.get("measuredRps").doubleValue())).containsExactly(500.0,
				750.0, 900.0);
		assertThat(shares.valueStream().map((share) -> share.get("predictedRps").doubleValue())).containsExactly(600.0,
				900.0, 1080.0);
		assertThat(shares.get(1).get("measuredP95").doubleValue()).isEqualTo(3.0);
		assertThat(shares.get(1).get("predictedP95").doubleValue()).isEqualTo(2.7);
	}

	// at nine tenths of each knee: 10 ms measured, about 3 ms predicted
	@Test
	void of_aTailTooThinNearTheKnee_fails() {
		JsonNode shape = LatencyShape.of(JsonText.read(Comparisons.JAVA_MIXED_LIKE));

		JsonNode last = shape.get("shares").get(2);
		assertThat(last.get("within").booleanValue()).isFalse();
		assertThat(last.get("ratio").doubleValue()).isCloseTo(0.29, within(0.01));
		assertThat(shape.get("pass").booleanValue()).isFalse();
	}

	// the model's p95 at 1,100 req/s up from 3 ms to 8: about 6.5 ms at 1,080, against 10
	@Test
	void of_aCurveWithinTheToleranceAtEachShare_passesCountingTheShares() {
		String thick = Comparisons.JAVA_MIXED_LIKE.replace("\"predicted\": {\"p95\": 3.0,",
				"\"predicted\": {\"p95\": 8.0,");

		JsonNode shape = LatencyShape.of(JsonText.read(thick));

		assertThat(shape.get("pass").booleanValue()).isTrue();
		assertThat(shape.get("judged").intValue()).isEqualTo(3);
	}

	// half of a measured knee at 900 req/s is 450, below the ladder's first step
	@Test
	void of_aShareBelowTheFirstStep_judgesTheOthers() {
		String low = Comparisons.JAVA_MIXED_LIKE.replace("\"measuredKnee\": {\"kneeRps\": 1000.0,",
				"\"measuredKnee\": {\"kneeRps\": 900.0,");

		JsonNode shape = LatencyShape.of(JsonText.read(low));

		assertThat(shape.get("judged").intValue()).isEqualTo(2);
		assertThat(shape.get("shares").get(0).get("within").isNull()).isTrue();
	}

	// knees just above the first step put every share below it: no share is judged, and
	// a check of no share does not pass
	@Test
	void of_noShareOnBothCurves_makesNoCheck() {
		String low = Comparisons.JAVA_MIXED_LIKE
			.replace("\"measuredKnee\": {\"kneeRps\": 1000.0,", "\"measuredKnee\": {\"kneeRps\": 510.0,")
			.replace("\"predictedKnee\": {\"kneeRps\": 1200.0,", "\"predictedKnee\": {\"kneeRps\": 510.0,");

		JsonNode shape = LatencyShape.of(JsonText.read(low));

		assertThat(shape.isNull()).isTrue();
	}

	@Test
	void of_aKneeBeyondTheLadder_makesNoCheck() {
		String above = Comparisons.JAVA_MIXED_LIKE.replace(
				"\"measuredKnee\": {\"kneeRps\": 1000.0, \"bound\": \"interpolated\", \"between\": [900, 1100]}",
				"\"measuredKnee\": {\"kneeRps\": null, \"bound\": \"above\"}");

		JsonNode shape = LatencyShape.of(JsonText.read(above));

		assertThat(shape.isNull()).isTrue();
	}

}
