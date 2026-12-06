package io.archsim.model.upgrade;

import java.util.List;

import tools.jackson.databind.node.ObjectNode;

/**
 * A document upgraded to the current schema, a note for each step it took
 * ({@code migrated schema 1.5 -> 1.6}), and a note for each value a step changed
 * (ADR-0139).
 *
 * @param document the upgraded document; a copy, the input is not changed
 * @param notes the steps, in order; empty when it was current already
 * @param changes the values the steps changed, in the order they changed them; empty when
 * no step changed a value
 */
public record Upgraded(ObjectNode document, List<String> notes, List<UpgradeChange> changes) {

	public Upgraded {
		notes = List.copyOf(notes);
		changes = List.copyOf(changes);
	}
}
