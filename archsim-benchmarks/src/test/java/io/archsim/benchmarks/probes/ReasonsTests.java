package io.archsim.benchmarks.probes;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The end of what a failed command said, as a probe's log keeps it.
 */
class ReasonsTests {

	@Test
	void tail_aLongReason_keepsItsEnd() {
		String said = "x".repeat(Reasons.KEPT) + "container is not running\n";

		assertThat(Reasons.tail(said)).hasSize(Reasons.KEPT).endsWith("container is not running");
	}

	@Test
	void tail_aShortReason_isAllOfIt() {
		assertThat(Reasons.tail("  no such service\n")).isEqualTo("no such service");
	}

}
