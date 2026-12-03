package io.archsim.benchmarks.mechanism;

/**
 * Comparisons the mechanism checks are tested on.
 */
final class Comparisons {

	/**
	 * Measured knee 1,000 req/s, predicted 1,200: java-mixed's pattern, the model's CPU
	 * climbing above the stack's and its tail too thin near the knee.
	 */
	static final String JAVA_MIXED_LIKE = """
			{"experiment": "java-mixed",
			 "measuredKnee": {"kneeRps": 1000.0, "bound": "interpolated", "between": [900, 1100]},
			 "predictedKnee": {"kneeRps": 1200.0, "bound": "interpolated", "between": [1100, 1300]},
			 "rows": [
			  {"offeredRps": 500, "measured": {"p95": 2.0, "successRate": 1.0},
			   "predicted": {"p95": 2.0, "successRate": 1.0},
			   "resources": {"api-java": {"measured": {"cores": 0.50}, "predicted": {"cores": 0.55}},
			                 "postgres": {"measured": {"cores": 0.05}, "predicted": {"cores": 0.10}}}},
			  {"offeredRps": 750, "measured": {"p95": 3.0, "successRate": 1.0},
			   "predicted": {"p95": 2.4, "successRate": 1.0},
			   "resources": {"api-java": {"measured": {"cores": 0.75}, "predicted": {"cores": 0.90}}}},
			  {"offeredRps": 900, "measured": {"p95": 10.0, "successRate": 1.0},
			   "predicted": {"p95": 2.7, "successRate": 1.0},
			   "resources": {"api-java": {"measured": {"cores": 0.90}, "predicted": {"cores": 1.40}}}},
			  {"offeredRps": 1100, "measured": {"p95": 120.0, "successRate": 1.0},
			   "predicted": {"p95": 3.0, "successRate": 1.0},
			   "resources": {"api-java": {"measured": {"cores": 1.10}, "predicted": {"cores": 2.00}}}},
			  {"offeredRps": 1300, "measured": {"p95": 400.0, "successRate": 0.9},
			   "predicted": {"p95": 1900.0, "successRate": 0.5},
			   "resources": {"api-java": {"measured": {"cores": 1.20}, "predicted": {"cores": 2.00}}}}],
			 "kneeSearchRows": [
			  {"offeredRps": 1000, "measured": {"p95": 40.0, "successRate": 1.0},
			   "predicted": {"p95": 2.9, "successRate": 1.0}}]}""";

	/** A comparison of a run that read no container's resources. */
	static final String WITHOUT_RESOURCES = """
			{"experiment": "java-mixed",
			 "measuredKnee": {"kneeRps": 1000.0, "bound": "interpolated"},
			 "predictedKnee": {"kneeRps": 1200.0, "bound": "interpolated"},
			 "rows": [{"offeredRps": 500, "measured": {"p95": 2.0, "successRate": 1.0},
			           "predicted": {"p95": 2.0, "successRate": 1.0}}]}""";

	private Comparisons() {
	}

}
