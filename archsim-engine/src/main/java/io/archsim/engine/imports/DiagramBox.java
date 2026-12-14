package io.archsim.engine.imports;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.load.ComponentFamily;

/**
 * A box of an architecture diagram, as its reader found it: what it is called, and what
 * the diagram states it is.
 *
 * @param id its id in the diagram
 * @param label its name, the label its part gets
 * @param technology the text that says what it runs (C4's technology, a flowchart box's
 * further lines); empty for none
 * @param family the kind of part the diagram draws it as (a cylinder, a C4 person);
 * {@code null} when it draws a plain box
 * @param external whether the diagram puts it outside the design (C4's {@code _Ext})
 * @param drawnAs how it is drawn, in words for the report: {@code drawn as a cylinder},
 * {@code a C4 ContainerDb}; empty for a plain box
 * @param exported the settings ArchSim's own export states for it, when the diagram is
 * that export, whose family is then the part's exactly; {@code null} otherwise
 */
record DiagramBox(String id, String label, String technology, @Nullable ComponentFamily family, boolean external,
		String drawnAs, @Nullable ObjectNode exported) {

	/**
	 * A box the diagram draws plainly.
	 * @param id its id
	 * @param label its name
	 * @param technology what it runs, in words; empty for none
	 * @return the box
	 */
	static DiagramBox plain(String id, String label, String technology) {
		return new DiagramBox(id, label, technology, null, false, "", null);
	}

	/**
	 * The same box, drawn as a kind of part.
	 * @param drawn the kind
	 * @param words how it is drawn, in words for the report
	 * @return the box
	 */
	DiagramBox drawnAs(ComponentFamily drawn, String words) {
		return new DiagramBox(this.id, this.label, this.technology, drawn, this.external, words, this.exported);
	}

	/**
	 * All the words it is named by: its label and what it runs.
	 * @return them, separated by a space
	 */
	String text() {
		return this.technology.isEmpty() ? this.label : this.label + " " + this.technology;
	}

}
