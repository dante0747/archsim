package io.archsim.engine.simulator;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import io.archsim.engine.reporting.SimulatedRun;
import io.archsim.engine.run.PreparedRun;
import io.archsim.engine.run.RunPreparer;
import io.archsim.engine.simulation.SimulationLimits;
import io.archsim.model.component.ComponentRegistry;
import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.pricing.PriceSnapshots;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The attempts a finished run's links made into a part, which its accounting holds to the
 * part's own arrivals: counted by the links, and known only once the run drained.
 */
class LinkAttemptsTests {

	private final ComponentRegistry registry = StandardComponents.registry();

	private final RunPreparer preparer = new RunPreparer(this.registry, PriceSnapshots.shipped());

	@Test
	void attemptsInto_aPartLinksCallInADrainedRun_isItsArrivals() {
		SimulatedRun run = simulate(SmallDesigns.clientsCallingAnApi(SmallDesigns.QUIET));
		long arrivals = run.context().component("api").metrics().arrivals().total();

		assertThat(arrivals).isPositive();
		assertThat(run.attemptsInto("api")).hasValue(arrivals);
	}

	@Test
	void attemptsInto_aPartNoLinkCalls_isEmpty() {
		SimulatedRun run = simulate(SmallDesigns.clientsCallingAnApi(SmallDesigns.QUIET));

		assertThat(run.attemptsInto("clients")).isEmpty();
	}

	@Test
	void attemptsInto_aRunThatDidNotDrain_isEmpty() {
		SimulatedRun run = simulate(SmallDesigns.clientsCallingAnApiOverASlowLink(SmallDesigns.UNDRAINED));

		assertThat(run.attemptsInto("api")).isEmpty();
	}

	private SimulatedRun simulate(JsonNode design) {
		PreparedRun prepared = this.preparer.prepare(design, null, SimulationLimits.DEFAULT, null);
		RunBudget budget = new RunBudget(SimulationLimits.DEFAULT, System::nanoTime);
		return new RunSimulation(this.registry, prepared, budget, RunObserver.NONE).simulate();
	}

}
