package io.archsim.engine.simulator;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.archsim.engine.simulation.SimulationLimits;
import io.archsim.model.upgrade.UpgradeChange;

import static org.assertj.core.api.Assertions.assertThat;

/** What a run asks for: each wither changes its own part of the request and no other. */
class RunRequestTests {

	private static final SimulationLimits LIMITS = new SimulationLimits(1_000, 60.0);

	private static final RunRequest COMPLETE = new RunRequest("peak", 7L, SimulationMode.SAMPLED, LIMITS, true,
			List.of());

	@Test
	void of_aScenario_isTheWholeRunWithTheWorkloadsSeedWithinTheEnginesLimits() {
		RunRequest request = RunRequest.of("peak");

		assertThat(request)
			.isEqualTo(new RunRequest("peak", null, SimulationMode.FULL, SimulationLimits.DEFAULT, false, List.of()));
	}

	@Test
	void withSeed_aRequest_changesOnlyItsSeed() {
		RunRequest request = COMPLETE.withSeed(11);

		assertThat(request).isEqualTo(new RunRequest("peak", 11L, SimulationMode.SAMPLED, LIMITS, true, List.of()));
	}

	@Test
	void withMode_aRequest_changesOnlyItsMode() {
		RunRequest request = COMPLETE.withMode(SimulationMode.FULL);

		assertThat(request).isEqualTo(new RunRequest("peak", 7L, SimulationMode.FULL, LIMITS, true, List.of()));
	}

	@Test
	void withLimits_aRequest_changesOnlyItsLimits() {
		RunRequest request = COMPLETE.withLimits(SimulationLimits.DEFAULT);

		assertThat(request)
			.isEqualTo(new RunRequest("peak", 7L, SimulationMode.SAMPLED, SimulationLimits.DEFAULT, true, List.of()));
	}

	@Test
	void withUpgrades_aRequest_carriesWhatUpgradingItsDesignChangedAndChangesNothingElse() {
		UpgradeChange raised = new UpgradeChange("api", null, "scaleIntervalS", "raised");

		RunRequest request = COMPLETE.withUpgrades(List.of(raised));

		assertThat(request)
			.isEqualTo(new RunRequest("peak", 7L, SimulationMode.SAMPLED, LIMITS, true, List.of(raised)));
	}

	@Test
	void withCpuQueues_aRequest_asksForItsPartsCpuQueuesAndChangesNothingElse() {
		RunRequest request = RunRequest.of("peak").withCpuQueues();

		assertThat(request)
			.isEqualTo(new RunRequest("peak", null, SimulationMode.FULL, SimulationLimits.DEFAULT, true, List.of()));
	}

}
