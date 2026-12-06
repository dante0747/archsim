package io.archsim.engine.reporting;

import java.util.OptionalInt;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.engine.metrics.Timeline;
import io.archsim.engine.runtime.NodeMetrics;
import io.archsim.engine.runtime.Outcome;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A part's accounting over the whole run: every request that arrived ended once or is
 * still in progress, none was answered more often than it arrived, and the part's
 * arrivals are the attempts its links made to it, counted by the links.
 */
class PartAccountingTests {

	private final NodeMetrics metrics = new NodeMetrics(new Timeline(1000, 0, 1000), OptionalInt.empty());

	@Test
	void write_requestsThatEachEnded_hold() {
		this.metrics.arrive(10);
		this.metrics.arrive(20);
		this.metrics.depart(30, Outcome.OK, null);
		this.metrics.depart(40, Outcome.OK, null);

		JsonNode accounting = PartAccounting.write(this.metrics, OptionalLong.of(2));

		assertThat(accounting).hasToString("{\"arrivals\":2,\"completed\":2,\"failedDownstream\":0,\"rejected\":0,"
				+ "\"inProgress\":0,\"invariantHolds\":true}");
	}

	@Test
	void write_aRequestStillInProgress_holds() {
		this.metrics.arrive(10);

		JsonNode accounting = PartAccounting.write(this.metrics, OptionalLong.empty());

		assertThat(accounting.get("invariantHolds").booleanValue()).isTrue();
	}

	@Test
	void write_aRequestAnsweredTwice_doesNotHold() {
		this.metrics.arrive(10);
		this.metrics.depart(20, Outcome.OK, null);
		this.metrics.depart(30, Outcome.OK, null);
		// none in progress again: only the lowest level shows the double answer
		this.metrics.arrive(40);

		JsonNode accounting = PartAccounting.write(this.metrics, OptionalLong.of(2));

		assertThat(accounting.get("invariantHolds").booleanValue()).isFalse();
	}

	@Test
	void write_fewerArrivalsThanItsLinksAttempted_doesNotHold() {
		this.metrics.arrive(10);
		this.metrics.depart(20, Outcome.OK, null);

		JsonNode accounting = PartAccounting.write(this.metrics, OptionalLong.of(2));

		assertThat(accounting.get("invariantHolds").booleanValue()).isFalse();
	}

	@Test
	void write_aPartNoLinkCalls_isJudgedByItsOwnCounts() {
		this.metrics.arrive(10);
		this.metrics.depart(20, Outcome.OK, null);

		JsonNode accounting = PartAccounting.write(this.metrics, OptionalLong.empty());

		assertThat(accounting.get("invariantHolds").booleanValue()).isTrue();
	}

}
