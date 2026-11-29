package io.archsim.engine.parity;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * The Java's breaking point read as the frozen engine's where its knee departs
 * (ADR-0119): a sweep's analysis once the Java saturates where Python's knee was and its
 * knee lies after Python's heaviest step within the objectives; a check's measurement,
 * its breaking point's regression and its headline once each knee lies in the grid's step
 * above Python's; and nothing else. {@link KneeTextDeparturesTests} holds a check's text.
 */
class KneeDeparturesTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	/**
	 * Python's analysis: within the objectives at 500 req/s, missing them at 575, its
	 * knee the step at 650 req/s that fell behind.
	 */
	private static final JsonNode PYTHON = JSON.readTree("""
			{"rows": [{"rps": 500.0, "throughput": 499.0}, {"rps": 575.0, "throughput": 572.0},
			          {"rps": 650.0, "throughput": 560.0}],
			 "knee": {"rps": 650.0, "throughput": 560.0}, "kneeReason": "throughput",
			 "maxWithinSlo": {"rps": 500.0, "throughput": 499.0}, "saturatedAt": "API",
			 "verdict": "Holds 500 req/s within the objectives; saturates around 650 req/s at API."}""");

	/** The Java's knee of the same steps: between 500 req/s and 575. */
	private static final String KNEE = """
			{"rps": 566.0, "bound": "interpolated", "met": 500.0, "missed": 575.0}""";

	/**
	 * The Java's saturation of the same steps: at 650 req/s, at the 572 req/s the steps
	 * reached up to it.
	 */
	private static final String SATURATION = """
			{"rps": 572.0, "step": 650.0, "reason": "throughput"}""";

	/** Python's analysis of a design that misses the objectives at its lightest step. */
	private static final JsonNode PYTHON_MISSING = JSON.readTree("""
			{"rows": [{"rps": 500.0, "throughput": 499.0}], "knee": null, "kneeReason": null,
			 "maxWithinSlo": null, "saturatedAt": "API",
			 "verdict": "Misses the objectives already at 500 req/s, the lightest step."}""");

	/**
	 * Python's check: its breaking point dropped from 520 req/s to 200, and regressed.
	 */
	private static final JsonNode PYTHON_CHECK = check(520.0, 200.0, 200.0, true);

	@Test
	void asRecorded_anAnalysisThatSaturatesWherePythonsKneeWas_readsAsPythons() {
		JsonNode java = analysis(KNEE, SATURATION);

		JsonNode read = KneeDepartures.asRecorded(java, PYTHON);

		assertThat(read).isEqualTo(PYTHON);
		assertThat(read.propertyNames()).containsExactlyElementsOf(PYTHON.propertyNames());
	}

	@Test
	void asRecorded_anAnalysisThatSaturatesAtAnotherStep_isRefused() {
		JsonNode java = analysis(KNEE, """
				{"rps": 572.0, "step": 575.0, "reason": "throughput"}""");

		assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> KneeDepartures.asRecorded(java, PYTHON))
			.withMessageContaining("saturates");
	}

	@Test
	void asRecorded_anAnalysisThatSaturatesForAnotherReason_isRefused() {
		JsonNode java = analysis(KNEE, """
				{"rps": 572.0, "step": 650.0, "reason": "latency"}""");

		assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> KneeDepartures.asRecorded(java, PYTHON))
			.withMessageContaining("saturates");
	}

	@Test
	void asRecorded_anAnalysisThatSaturatesOffThePlateauPythonsStepsReached_isRefused() {
		JsonNode java = analysis(KNEE, """
				{"rps": 560.0, "step": 650.0, "reason": "throughput"}""");

		assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> KneeDepartures.asRecorded(java, PYTHON))
			.withMessageContaining("saturates");
	}

	@Test
	void asRecorded_anAnalysisWhoseKneeIsNotFromPythonsHeaviestStepWithinTheObjectives_isRefused() {
		JsonNode java = analysis("""
				{"rps": 600.0, "bound": "interpolated", "met": 575.0, "missed": 650.0}""", SATURATION);

		assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> KneeDepartures.asRecorded(java, PYTHON))
			.withMessageContaining("heaviest step");
	}

	@Test
	void asRecorded_anAnalysisWhoseKneeIsPastTheStepAfterPythonsHeaviest_isRefused() {
		JsonNode java = analysis("""
				{"rps": 575.0, "bound": "interpolated", "met": 500.0, "missed": 575.0}""", SATURATION);

		assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> KneeDepartures.asRecorded(java, PYTHON))
			.withMessageContaining("heaviest step");
	}

	@Test
	void asRecorded_anAnalysisMissingTheObjectivesAtTheLightestStep_readsAsPythons() {
		JsonNode java = JSON.readTree("""
				{"rows": [{"rps": 500.0, "throughput": 499.0}],
				 "knee": {"rps": null, "bound": "below", "met": null, "missed": 500.0}, "saturation": null,
				 "maxWithinSlo": null, "saturatedAt": "API",
				 "verdict": "Misses the objectives already at 500 req/s, the lightest step."}""");

		assertThat(KneeDepartures.asRecorded(java, PYTHON_MISSING)).isEqualTo(PYTHON_MISSING);
	}

	@Test
	void asRecorded_anAnalysisWhoseKneeIsBetweenTwoStepsAtOneLoad_readsAsPythons() {
		// two steps at 500 req/s, the first within the objectives and the second not: the
		// knee is that load
		JsonNode python = JSON.readTree("""
				{"rows": [{"rps": 500.0, "throughput": 499.0}, {"rps": 500.0, "throughput": 470.0}],
				 "knee": {"rps": 500.0, "throughput": 470.0}, "kneeReason": "throughput",
				 "maxWithinSlo": {"rps": 500.0, "throughput": 499.0}, "saturatedAt": "API",
				 "verdict": "Holds 500 req/s within the objectives; saturates around 500 req/s at API."}""");
		JsonNode java = JSON.readTree("""
				{"rows": [{"rps": 500.0, "throughput": 499.0}, {"rps": 500.0, "throughput": 470.0}],
				 "knee": {"rps": 500.0, "bound": "interpolated", "met": 500.0, "missed": 500.0},
				 "saturation": {"rps": 499.0, "step": 500.0, "reason": "throughput"},
				 "maxWithinSlo": {"rps": 500.0, "throughput": 499.0}, "saturatedAt": "API",
				 "verdict": "Holds about 500 req/s within the objectives; saturates at about 499 req/s at API."}""");

		assertThat(KneeDepartures.asRecorded(java, python)).isEqualTo(python);
	}

	@Test
	void asRecorded_aMeasurementWhoseKneeIsInTheStepAbovePythons_readsAsPythons() {
		JsonNode python = measurement(520.0, "Python's");
		JsonNode java = measurement(537.6, "the Java's");

		assertThat(KneeDepartures.asRecorded(java, python)).isEqualTo(python);
	}

	@Test
	void asRecorded_aMeasurementWhoseKneeIsPastTheStepAbovePythons_isRefused() {
		JsonNode java = measurement(610.0, "the Java's");

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> KneeDepartures.asRecorded(java, measurement(520.0, "Python's")))
			.withMessageContaining("step above");
	}

	@Test
	void asRecorded_aMeasurementWhoseKneeIsBelowPythons_isRefused() {
		JsonNode java = measurement(510.0, "the Java's");

		assertThatExceptionOfType(AssertionError.class)
			.isThrownBy(() -> KneeDepartures.asRecorded(java, measurement(520.0, "Python's")))
			.withMessageContaining("step above");
	}

	@Test
	void asRecorded_aCheckWhoseKneesLieInTheStepAbovePythons_readsAsPythons() {
		JsonNode java = check(538.4, 263.0, 263.0, true);

		assertThat(KneeDepartures.asRecorded(java, PYTHON_CHECK)).isEqualTo(PYTHON_CHECK);
	}

	@Test
	void asRecorded_aCheckWhoseRegressionHasAKneePastTheStepAbovePythons_isRefused() {
		JsonNode java = check(538.4, 263.0, 290.0, true);

		assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> KneeDepartures.asRecorded(java, PYTHON_CHECK))
			.withMessageContaining("290.0")
			.withMessageContaining("step above");
	}

	@Test
	void asRecorded_aCheckWhoseBreakingPointDidNotRegressAsPythonsDid_keepsWhetherItRegressed() {
		JsonNode java = check(538.4, 263.0, 263.0, false);

		JsonNode read = KneeDepartures.asRecorded(java, PYTHON_CHECK);

		assertThat(read.at("/regressions/0/regressed").asBoolean()).isFalse();
		assertThat(read.at("/regressions/0/current").doubleValue()).isEqualTo(200.0);
	}

	// the Java's analysis of the steps Python's analysed, its knee and saturation given
	private static JsonNode analysis(String knee, String saturation) {
		return JSON.readTree("""
				{"rows": [{"rps": 500.0, "throughput": 499.0}, {"rps": 575.0, "throughput": 572.0},
				          {"rps": 650.0, "throughput": 560.0}],
				 "knee": %s, "saturation": %s, "maxWithinSlo": {"rps": 500.0, "throughput": 499.0},
				 "saturatedAt": "API",
				 "verdict": "Holds about 566 req/s within the objectives; saturates at about 572 req/s at API."}"""
			.formatted(knee, saturation));
	}

	// a check's measurement on a grid in steps of 80 req/s
	private static JsonNode measurement(double knee, String verdict) {
		return JSON.readTree("""
				{"knee": %s, "kneeVerdict": "%s", "kneeRange": [200, 600], "kneeResolution": 80.0}""".formatted(knee,
				verdict));
	}

	// a check on a grid in steps of 80 req/s: the knees its measurements found, the
	// current knee its regression names, and whether that regressed
	private static JsonNode check(double baseline, double current, double regression, boolean regressed) {
		return JSON.readTree("""
				{"baseline": %s, "current": %s,
				 "headline": "p95 goes up; breaking point drops from %d req/s to %d req/s",
				 "regressions": [{"baseline": %s, "change": %s, "current": %s, "label": "Breaking point",
				                  "metric": "knee", "regressed": %s, "resolution": 80.0}]}""".formatted(
				measurement(baseline, "Holds the load."), measurement(current, "Holds the load."), Math.round(baseline),
				Math.round(regression), baseline, (regression - baseline) / baseline, regression, regressed));
	}

}
