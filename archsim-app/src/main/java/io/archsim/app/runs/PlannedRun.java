package io.archsim.app.runs;

import java.util.List;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.run.QuickCheck;
import io.archsim.model.upgrade.UpgradeChange;

/**
 * A run planned to be queued: the design to store with it, the scenario it simulates and
 * the seed it runs with, whether a quick check can answer it, and what upgrading its
 * design changed.
 *
 * @param scenarioId the scenario, if any
 * @param scenarioName its name
 * @param seed the seed the run simulates with
 * @param document the design to store, upgraded to the current schema
 * @param quickCheck whether sampled mode can answer the run
 * @param upgrades what upgrading the design to the current schema changed, which the
 * stored design no longer shows (ADR-0139)
 */
record PlannedRun(@Nullable String scenarioId, @Nullable String scenarioName, long seed, ObjectNode document,
		QuickCheck quickCheck, List<UpgradeChange> upgrades) {

	PlannedRun {
		upgrades = List.copyOf(upgrades);
	}

}
