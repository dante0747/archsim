package io.archsim.benchmarks.judgement;

import java.util.Optional;
import java.util.function.Function;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.judgement.CheckJudgement.Verdicts;
import io.archsim.benchmarks.results.KeptRun;
import io.archsim.benchmarks.results.ResultFiles;

/**
 * Each run's consistency with its calibration (ADR-0125), judged run by run: its
 * committed {@code calibration-check.json}, written by the engine before a change,
 * against the check the engine after it makes. A check not made is not passed.
 *
 * @param today a kept run's check on the engine after the change
 */
record CalibrationConsistency(Function<KeptRun, Optional<ObjectNode>> today) implements RunCheck {

	@Override
	public String name() {
		return Judge.CALIBRATION;
	}

	@Override
	public Verdicts verdicts(JudgedRun run) {
		boolean before = ResultFiles.read(run.kept().file(KeptRun.CALIBRATION_CHECK))
			.map(CalibrationConsistency::consistent)
			.orElse(false);
		return new Verdicts(before, this.today.apply(run.kept()).map(CalibrationConsistency::consistent).orElse(false));
	}

	private static boolean consistent(JsonNode check) {
		JsonNode consistent = check.at("/checks/consistent");
		return consistent.isBoolean() && consistent.booleanValue();
	}

}
