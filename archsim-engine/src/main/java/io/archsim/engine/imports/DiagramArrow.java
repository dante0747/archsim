package io.archsim.engine.imports;

/**
 * An arrow or a line of an architecture diagram, between two boxes.
 *
 * @param from the box at its tail
 * @param to the box at its head
 * @param label its text; empty for none
 * @param direction which ends have arrowheads
 */
record DiagramArrow(String from, String to, String label, Direction direction) {

	/** Which ends of a line have arrowheads. */
	enum Direction {

		/** The head alone: the tail's box calls the head's. */
		FORWARD,

		/** Both ends: who calls whom is not said. */
		BOTH,

		/** Neither end: who calls whom is not said. */
		NONE

	}

}
