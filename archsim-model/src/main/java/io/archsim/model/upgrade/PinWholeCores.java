package io.archsim.model.upgrade;

import java.util.function.Consumer;

import tools.jackson.databind.node.ObjectNode;

/**
 * The step to schema 1.11, from which a vCPU of a service, database or cache counts as a
 * hyperthread unless its design, its instance family or its platform says otherwise
 * (ADR-0091). Before it every vCPU that set no sibling speed was a whole core, so the
 * step says so once, for the whole design: it sets the architecture's
 * {@code siblingSpeed} to 1, and the design keeps the results it gave, and notes it
 * (ADR-0139). Its parts are left as they are, and so is a sibling speed the architecture
 * already sets. A document without an architecture has no part to pin.
 */
final class PinWholeCores implements UpgradeStep {

	/**
	 * The architecture's sibling speed, as schema 1.11 writes it: a step reads and writes
	 * the JSON of its schema, below the records that read the current one.
	 */
	private static final String SIBLING_SPEED = "siblingSpeed";

	/** The sibling speed of vCPUs that are whole cores. */
	private static final int WHOLE_CORES = 1;

	/** What the step says of the sibling speed it sets. */
	private static final String PINNED = SIBLING_SPEED + ": set to " + WHOLE_CORES + " for the design by the upgrade"
			+ " to schema 1.11, so its vCPUs stay whole cores, as before; clear it to count them as hyperthread pairs,"
			+ " the default from 1.11.";

	@Override
	public ObjectNode apply(ObjectNode document, Consumer<UpgradeChange> changed) {
		if (document.get("architecture") instanceof ObjectNode architecture && !architecture.has(SIBLING_SPEED)) {
			architecture.put(SIBLING_SPEED, WHOLE_CORES);
			changed.accept(new UpgradeChange(null, null, SIBLING_SPEED, PINNED));
		}
		return document;
	}

}
