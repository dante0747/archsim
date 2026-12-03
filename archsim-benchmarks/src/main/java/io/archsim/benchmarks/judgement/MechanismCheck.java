package io.archsim.benchmarks.judgement;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.judgement.CheckJudgement.Verdicts;
import io.archsim.benchmarks.mechanism.MechanismChecks;

/**
 * One of the checks of how a model reaches its knee ({@link MechanismChecks}), judged run
 * by run: each side's development check, with the cpusets the run recorded.
 *
 * @param name the check's name ({@link MechanismChecks#NAMES})
 */
record MechanismCheck(String name) implements RunCheck {

	@Override
	public Verdicts verdicts(JudgedRun run) {
		return new Verdicts(passes(run.run().before(), run.environment()),
				passes(run.run().after(), run.environment()));
	}

	private boolean passes(JsonNode check, JsonNode environment) {
		return MechanismChecks.passes(MechanismChecks.check(this.name, check.get("comparison"), environment));
	}

}
