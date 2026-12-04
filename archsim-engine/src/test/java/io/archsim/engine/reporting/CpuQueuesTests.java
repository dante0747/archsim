package io.archsim.engine.reporting;

import org.junit.jupiter.api.Test;

import io.archsim.engine.metrics.Gauge;
import io.archsim.engine.metrics.Timeline;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A part's CPU queue as a report gives it: its mean over the window, to four decimals.
 */
class CpuQueuesTests {

	private final Timeline timeline = new Timeline(1000, 0, 1000);

	@Test
	void mean_workWaitingAThirdOfTheWindow_isRoundedToFourDecimals() {
		Gauge queue = new Gauge(this.timeline);
		queue.add(0, 1);
		queue.add(1000.0 / 3, -1);
		queue.finish(1000);

		assertThat(CpuQueues.mean(queue)).isEqualTo(0.3333);
	}

}
