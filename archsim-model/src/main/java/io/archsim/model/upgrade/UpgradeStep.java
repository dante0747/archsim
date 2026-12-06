package io.archsim.model.upgrade;

import java.util.function.Consumer;

import tools.jackson.databind.node.ObjectNode;

/**
 * What one upgrade step does to a document of its older schema: it may change the
 * document, and it notes each value it changes (ADR-0139).
 */
@FunctionalInterface
public interface UpgradeStep {

	/**
	 * Applies the step.
	 * @param document the document, of the step's older schema; the step may change it
	 * @param changed takes a note for each value the step changes, in the order it
	 * changes them
	 * @return the document, of the step's newer schema
	 */
	ObjectNode apply(ObjectNode document, Consumer<UpgradeChange> changed);

}
