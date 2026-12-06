package io.archsim.mcp;

import tools.jackson.databind.JsonNode;

import io.archsim.engine.parity.RequestShareDepartures;

/**
 * The recorded session's {@code compare} answers, read as the Python server's where a
 * share of requests is judged otherwise (ADR-0136, {@link RequestShareDepartures}): the
 * Java judges the success, error and timeout rates on their side that was the smaller in
 * the first run, and calls them about the same within the noise of the requests counted.
 */
final class CompareAnswers {

	private static final DepartedAnswers ANSWERS = new DepartedAnswers("compare", RequestShareDepartures::asRecorded);

	private CompareAnswers() {
	}

	/**
	 * An answer of the Java's, with Python's verdicts on its shares of requests where
	 * they depart as the rule allows.
	 * @param request the request both servers answered
	 * @param python Python's answer
	 * @param java the Java's answer, changed in place
	 * @return the Java's answer
	 */
	static JsonNode asPython(JsonNode request, JsonNode python, JsonNode java) {
		return ANSWERS.read(request, python, java);
	}

}
