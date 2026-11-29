package io.archsim.engine.parity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A check's text read as the frozen engine's where its breaking point departs (ADR-0119):
 * the breaking point in its headline and its table row once each is Python's but for its
 * loads, each written from Python's up to the grid's step above it; and nothing else.
 */
class KneeTextDeparturesTests {

	private static final String PYTHONS_HEADLINE = "p95 goes up; breaking point drops from 520 req/s to 200 req/s; "
			+ "cost -$99 a month";

	@Test
	void headlineAsRecorded_loadsInTheStepAbovePythons_readsAsPythons() {
		String java = "p95 goes up; breaking point drops from 538 req/s to 263 req/s; cost -$99 a month";

		assertThat(KneeTextDepartures.headlineAsRecorded(java, PYTHONS_HEADLINE, 80)).isEqualTo(PYTHONS_HEADLINE);
	}

	@Test
	void headlineAsRecorded_aLoadBelowPythons_isTheJavas() {
		String java = "p95 goes up; breaking point drops from 510 req/s to 263 req/s; cost -$99 a month";

		assertThat(KneeTextDepartures.headlineAsRecorded(java, PYTHONS_HEADLINE, 80)).isEqualTo(java);
	}

	@Test
	void headlineAsRecorded_aLoadPastTheStepAbovePythons_isTheJavas() {
		String java = "p95 goes up; breaking point drops from 538 req/s to 290 req/s; cost -$99 a month";

		assertThat(KneeTextDepartures.headlineAsRecorded(java, PYTHONS_HEADLINE, 80)).isEqualTo(java);
	}

	@Test
	void headlineAsRecorded_aKneeBelowTheLightestLoadOnOneSideOnly_isTheJavas() {
		String java = "p95 goes up; breaking point drops from 538 req/s to 210 req/s";

		assertThat(KneeTextDepartures.headlineAsRecorded(java,
				"p95 goes up; breaking point drops from 520 req/s to below 200 req/s", 80))
			.isEqualTo(java);
	}

	@Test
	void headlineAsRecorded_loadsInThousandsInTheStepAbovePythons_readsAsPythons() {
		String python = "breaking point drops from 2.1k req/s to 1.3k req/s";

		assertThat(
				KneeTextDepartures.headlineAsRecorded("breaking point drops from 2.2k req/s to 1.3k req/s", python, 80))
			.isEqualTo(python);
	}

	@Test
	void headlineAsRecorded_aLoadInThousandsPastTheStepAbovePythons_isTheJavas() {
		String java = "breaking point drops from 2.3k req/s to 1.3k req/s";

		assertThat(
				KneeTextDepartures.headlineAsRecorded(java, "breaking point drops from 2.1k req/s to 1.3k req/s", 80))
			.isEqualTo(java);
	}

	@Test
	void asRecorded_aBreakingPointRowInTheStepAbovePythons_readsAsPythons() {
		String python = comment("520 req/s", "200 req/s", "-62%", "regressed");

		assertThat(KneeTextDepartures.asRecorded(comment("538 req/s", "263 req/s", "-51%", "regressed"), python))
			.isEqualTo(python);
	}

	@Test
	void asRecorded_aBreakingPointRowThatDidNotRegressAsPythonsDid_isTheJavas() {
		String java = comment("538 req/s", "263 req/s", "-51%", "");

		assertThat(KneeTextDepartures.asRecorded(java, comment("520 req/s", "200 req/s", "-62%", "regressed")))
			.isEqualTo(java);
	}

	@Test
	void asRecorded_aBreakingPointRowPastTheStepAbovePythons_isTheJavas() {
		String java = comment("538 req/s", "290 req/s", "-46%", "regressed");

		assertThat(KneeTextDepartures.asRecorded(java, comment("520 req/s", "200 req/s", "-62%", "regressed")))
			.isEqualTo(java);
	}

	@Test
	void asRecorded_aBreakingPointRowBelowTheLightestLoadOnOneSideOnly_isTheJavas() {
		String java = comment("538 req/s", "210 req/s", "-61%", "regressed");

		assertThat(KneeTextDepartures.asRecorded(java, comment("520 req/s", "< 200 req/s", "n/a", "regressed")))
			.isEqualTo(java);
	}

	@Test
	void asRecorded_aStepGiven_readsTheTextAtThatStep() {
		String python = "FAIL: p95 goes up; breaking point drops from 520 req/s to 200 req/s";

		assertThat(KneeTextDepartures.asRecorded("FAIL: p95 goes up; breaking point drops from 538 req/s to 263 req/s",
				python, 80))
			.isEqualTo(python);
	}

	@Test
	void gridStep_aCommentNamingTheStep_isThatStep() {
		assertThat(KneeTextDepartures.gridStep(comment("520 req/s", "200 req/s", "-62%", "regressed"))).isEqualTo(80.0);
	}

	@Test
	void gridStep_aStepInThousands_isReadAsRequestsASecond() {
		assertThat(KneeTextDepartures.gridStep("swept on one load grid in steps of 1.2k req/s, so")).isEqualTo(1200.0);
	}

	@Test
	void gridStep_aTextNamingNoStep_isNone() {
		assertThat(KneeTextDepartures.gridStep("FAIL: breaking point drops from 520 req/s to 200 req/s")).isZero();
	}

	// a check's comment: the breaking point's row, and the step of its load grid
	private static String comment(String baseline, String current, String change, String regressed) {
		return "| Breaking point | " + baseline + " | " + current + " | " + change + " | " + regressed + " |\n\n"
				+ "Both designs are swept on one load grid in steps of 80 req/s, so a drop of one step is not a "
				+ "regression.\n";
	}

}
