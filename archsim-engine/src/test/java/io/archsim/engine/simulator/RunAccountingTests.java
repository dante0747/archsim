package io.archsim.engine.simulator;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.pricing.PriceSnapshots;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every part's accounting holds where the recorded runs do not reach: a run that ends
 * while calls are still on their way to a part, which its links counted when they sent
 * them and the part counts when they arrive.
 */
class RunAccountingTests {

	private final Simulator simulator = new Simulator(StandardComponents.registry(), PriceSnapshots.shipped());

	@Test
	void run_endingWithCallsOnTheirWay_holdsEveryPartsAccounting() {
		JsonNode report = this.simulator.run(SmallDesigns.clientsCallingAnApiOverASlowLink(SmallDesigns.UNDRAINED),
				RunRequest.of(null));

		assertThat(report.at("/summary/accounting/drained").booleanValue()).isFalse();
		assertThat(report.get("nodes"))
			.allSatisfy((node) -> assertThat(node.at("/accounting/invariantHolds").booleanValue())
				.as(node.get("id").stringValue())
				.isTrue());
	}

}
