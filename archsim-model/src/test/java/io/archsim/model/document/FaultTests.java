package io.archsim.model.document;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Whether a fault, on from 20 s for 10 s, is on during a span of the run: a span shares a
 * moment with its window from its start until just before its end.
 */
class FaultTests {

	private static final Fault FAULT = new Fault("down", FaultKind.OUTAGE, "queue", 20, 10, 4.0, 200.0, null);

	@Test
	void overlaps_aSpanThatEndsAsItStarts_isFalse() {
		assertThat(FAULT.overlaps(19, 20)).isFalse();
	}

	@Test
	void overlaps_aSpanAcrossItsStart_isTrue() {
		assertThat(FAULT.overlaps(19.5, 20.5)).isTrue();
	}

	@Test
	void overlaps_aSpanInsideIt_isTrue() {
		assertThat(FAULT.overlaps(25, 26)).isTrue();
	}

	@Test
	void overlaps_aSpanAcrossItsEnd_isTrue() {
		assertThat(FAULT.overlaps(29.5, 30.5)).isTrue();
	}

	@Test
	void overlaps_aSpanThatStartsAsItEnds_isFalse() {
		assertThat(FAULT.overlaps(30, 31)).isFalse();
	}

}
