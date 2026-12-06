package io.archsim.mcp;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.parity.KneeDepartures;

/**
 * The recorded session's {@code breaking_point} answers, read as the Python server's
 * where their knee departs (ADR-0119, {@link KneeDepartures}): the Java's knee is the
 * highest load that meets the objectives, interpolated between steps, and where the
 * design stops keeping up is its saturation; Python called that step the knee. The
 * answer's structured content and the JSON text it carries are read so, and the tool's
 * description, which says so, is read as Python's in the list of tools once it is the one
 * listed here.
 */
final class KneeAnswers {

	private static final String BREAKING_POINT = "breaking_point";

	private static final DepartedAnswers ANSWERS = new DepartedAnswers(BREAKING_POINT, KneeDepartures::asRecorded);

	/** The {@code breaking_point} tool's description, as the Java's server gives it. */
	private static final String DESCRIPTION = "Find the knee, the highest load the design holds within its "
			+ "objectives, interpolated\n    between short constant-load runs from from_rps to to_rps (default half "
			+ "to three times the\n    baseline); where it saturates, at the throughput it plateaus at; and the "
			+ "bottleneck there.";

	private KneeAnswers() {
	}

	/**
	 * An answer of the Java's, with Python's knee where a breaking point's departs.
	 * @param request the request both servers answered
	 * @param python Python's answer
	 * @param java the Java's answer, changed in place
	 * @return the Java's answer
	 * @throws AssertionError when a departing figure is not where the rule puts it, or
	 * the tool's description is not the one listed
	 */
	static JsonNode asPython(JsonNode request, JsonNode python, JsonNode java) {
		if ("tools/list".equals(request.path("method").stringValue(""))) {
			return withPythonsDescription(python, java);
		}
		return ANSWERS.read(request, python, java);
	}

	// the list of tools with Python's description of breaking_point, once the Java's is
	// the one listed
	private static JsonNode withPythonsDescription(JsonNode python, JsonNode java) {
		for (JsonNode tool : java.at("/result/tools")) {
			if (BREAKING_POINT.equals(tool.path("name").stringValue("")) && tool instanceof ObjectNode written) {
				String description = written.path("description").stringValue("");
				if (!DESCRIPTION.equals(description)) {
					throw new AssertionError(
							"the Java describes breaking_point as \"" + description + "\", not as listed");
				}
				for (JsonNode pythons : python.at("/result/tools")) {
					if (BREAKING_POINT.equals(pythons.path("name").stringValue(""))) {
						written.set("description", pythons.path("description"));
					}
				}
			}
		}
		return java;
	}

}
