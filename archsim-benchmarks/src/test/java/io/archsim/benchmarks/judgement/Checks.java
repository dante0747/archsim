package io.archsim.benchmarks.judgement;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.JsonText;

/**
 * Development checks the judgement is tested on: a run's comparison with its knee error
 * and a ladder that met the objective, then missed it.
 */
final class Checks {

	private static final String CHECK = """
			{"experiment": "pg-mixed", "comparison": {"kneeError": %s,
			 "rows": [{"offeredRps": 500, "measured": {"p95": %s, "successRate": 1.0}},
			          {"offeredRps": 1000, "measured": {"p95": 20.0, "successRate": 1.0}},
			          {"offeredRps": 1500, "measured": {"p95": 80.0, "successRate": 1.0}}]}}""";

	private Checks() {
	}

	/**
	 * A check of a run with a knee.
	 * @param kneeError the knee's error
	 * @return the check
	 */
	static JsonNode knee(double kneeError) {
		return JsonText.read(CHECK.formatted(kneeError, 5.0));
	}

	/**
	 * A check of a run whose knee lies beyond the ladder.
	 * @return the check
	 */
	static JsonNode offTheLadder() {
		return JsonText.read(CHECK.formatted("null", 5.0));
	}

	/**
	 * A check of a disturbed run: its first step missed the objective below one that met
	 * it.
	 * @param kneeError the knee's error
	 * @return the check
	 */
	static JsonNode disturbed(double kneeError) {
		return JsonText.read(CHECK.formatted(kneeError, 200.0));
	}

}
