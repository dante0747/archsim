package io.archsim.app.projects;

import java.util.List;
import java.util.Objects;

import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.upgrade.UpgradeChange;

/**
 * A design as a project saves it, and what upgrading it to the current schema changed
 * (ADR-0139).
 *
 * @param json the design, upgraded, with its defaults written out
 * @param upgrades each value the upgrade changed, in order; empty when it changed none
 */
record NormalizedDesign(ObjectNode json, List<UpgradeChange> upgrades) {

	NormalizedDesign {
		Objects.requireNonNull(json, "json");
		upgrades = List.copyOf(upgrades);
	}

}
