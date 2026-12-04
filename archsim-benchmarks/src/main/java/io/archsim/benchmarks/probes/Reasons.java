package io.archsim.benchmarks.probes;

/**
 * Why a probe's reading failed, as its log keeps it: the end of what the failed command
 * said, where the cause usually is.
 */
final class Reasons {

	/** How much of what a failed command said the log keeps, from its end. */
	static final int KEPT = 300;

	private Reasons() {
	}

	/**
	 * The end of what a failed command said.
	 * @param said its errors, or its output when it wrote none
	 * @return at most the last {@value #KEPT} characters, stripped
	 */
	static String tail(String said) {
		String reason = said.strip();
		return reason.substring(Math.max(0, reason.length() - KEPT));
	}

}
