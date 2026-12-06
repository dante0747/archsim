package io.archsim.cli;

import java.io.PrintWriter;

import tools.jackson.databind.JsonNode;

import io.archsim.model.upgrade.Upgrades;

/**
 * What upgrading a design read from a file changes (ADR-0139), a line each on standard
 * error, {@code note: <what changed and why>}, printed as the design is read, before the
 * command checks or refuses it, so standard output stays what the command prints.
 */
final class UpgradeLines {

	private static final String PREFIX = "note: ";

	private UpgradeLines() {
	}

	/**
	 * Prints what upgrading a design changes.
	 * @param design the design as the file holds it
	 * @param stderr standard error
	 */
	static void print(JsonNode design, PrintWriter stderr) {
		Upgrades.changesOf(design).forEach((upgrade) -> stderr.println(PREFIX + upgrade.message()));
	}

}
