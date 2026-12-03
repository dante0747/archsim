package io.archsim.benchmarks.judgement;

import tools.jackson.databind.JsonNode;

import io.archsim.benchmarks.results.KeptRun;

/**
 * A paired run as the checks read it: its development checks under both labels, the kept
 * run they re-simulated, and the cpusets its {@code environment.json} recorded, each read
 * once.
 *
 * @param run the run's checks before and after the change
 * @param kept the kept run
 * @param environment its {@code environment.json}; an empty object when it has none
 */
record JudgedRun(PairedRun run, KeptRun kept, JsonNode environment) {

}
