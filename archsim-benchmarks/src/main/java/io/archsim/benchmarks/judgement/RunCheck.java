package io.archsim.benchmarks.judgement;

import io.archsim.benchmarks.judgement.CheckJudgement.Verdicts;

/**
 * A check judged run by run (ADR-0126's rule 2): its name, and its verdict on each paired
 * run before and after a change.
 */
interface RunCheck {

	/**
	 * The check's name, as a target names it.
	 * @return the name
	 */
	String name();

	/**
	 * The check's verdict on a run before and after the change; a check not made is not
	 * passed.
	 * @param run the run
	 * @return whether it passed before, and after
	 */
	Verdicts verdicts(JudgedRun run);

}
