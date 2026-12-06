package io.archsim.model;

import java.util.List;
import java.util.Objects;

import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.document.ArchitectureDocument;
import io.archsim.model.upgrade.UpgradeChange;

/**
 * A design read at the current schema, and what upgrading it there changed (ADR-0139).
 *
 * @param document the design, at the current schema
 * @param upgrades each value the upgrade changed, in order; empty when it changed none
 */
public record LoadedDesign(ArchitectureDocument document, List<UpgradeChange> upgrades) {

	public LoadedDesign {
		Objects.requireNonNull(document, "document");
		upgrades = List.copyOf(upgrades);
	}

	/**
	 * An answer about the design with what its upgrade changed
	 * ({@link UpgradeChange#noted}).
	 * @param answer the answer, to which the changes are added
	 * @return the answer
	 */
	public ObjectNode withUpgrades(ObjectNode answer) {
		return UpgradeChange.noted(answer, this.upgrades);
	}

}
