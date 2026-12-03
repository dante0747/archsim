package io.archsim.benchmarks.judgement;

import tools.jackson.databind.JsonNode;

/**
 * A kept run two engine labels re-simulated: its development checks before and after a
 * model change.
 *
 * @param experiment the run's experiment
 * @param calibratedAt when the run was calibrated, which names it
 * @param before the development check of the label before the change
 * @param after the development check of the label after it
 */
record PairedRun(String experiment, String calibratedAt, JsonNode before, JsonNode after) {

}
