package io.archsim.engine.simulator;

import java.util.List;

import org.jspecify.annotations.Nullable;

import io.archsim.engine.simulation.SimulationLimits;
import io.archsim.model.upgrade.UpgradeChange;

/**
 * What a run simulates of a design, and how.
 *
 * @param scenarioId the scenario to simulate; {@code null} for the design as drawn
 * @param seed the seed that replaces the workload's once the scenario is applied, as a
 * seed group's runs do; {@code null} for the workload's own
 * @param mode whether the run is simulated whole or may be answered from a sample
 * @param limits the most requests and wall-clock time the run may take
 * @param reportsCpuQueues whether a whole run's report gives each part with a CPU size
 * its CPU queue, how much of its CPU work waits for a free executor ({@code cpuQueues},
 * ADR-0133)
 * @param upgrades what upgrading the design to the current schema changed before it was
 * given to the run, as a queued run's design, stored upgraded, no longer shows: the
 * report notes them before what upgrading it now changes (ADR-0139)
 */
public record RunRequest(@Nullable String scenarioId, @Nullable Long seed, SimulationMode mode, SimulationLimits limits,
		boolean reportsCpuQueues, List<UpgradeChange> upgrades) {

	/**
	 * Copies what the design's upgrade changed, so the request does not change.
	 * @param scenarioId the scenario
	 * @param seed the seed
	 * @param mode whole or sampled
	 * @param limits the limits
	 * @param reportsCpuQueues whether the report gives the CPU queues
	 * @param upgrades what upgrading the design changed before the run
	 */
	public RunRequest {
		upgrades = List.copyOf(upgrades);
	}

	/**
	 * The whole run of a design or one of its scenarios, with the workload's seed, within
	 * the engine's limits.
	 * @param scenarioId the scenario; {@code null} for the design as drawn
	 * @return the request
	 */
	public static RunRequest of(@Nullable String scenarioId) {
		return new RunRequest(scenarioId, null, SimulationMode.FULL, SimulationLimits.DEFAULT, false, List.of());
	}

	/**
	 * This run with another seed.
	 * @param replacement the seed that replaces the workload's
	 * @return the request
	 */
	public RunRequest withSeed(long replacement) {
		return new RunRequest(this.scenarioId, replacement, this.mode, this.limits, this.reportsCpuQueues,
				this.upgrades);
	}

	/**
	 * This run in another mode.
	 * @param simulation whether it is simulated whole or may be answered from a sample
	 * @return the request
	 */
	public RunRequest withMode(SimulationMode simulation) {
		return new RunRequest(this.scenarioId, this.seed, simulation, this.limits, this.reportsCpuQueues,
				this.upgrades);
	}

	/**
	 * This run within other limits.
	 * @param bounds the most requests and wall-clock time it may take
	 * @return the request
	 */
	public RunRequest withLimits(SimulationLimits bounds) {
		return new RunRequest(this.scenarioId, this.seed, this.mode, bounds, this.reportsCpuQueues, this.upgrades);
	}

	/**
	 * This run with its parts' CPU queues in its report, as the benchmarks' comparison of
	 * the model's CPU wait with the measured one asks (ADR-0133).
	 * @return the request
	 */
	public RunRequest withCpuQueues() {
		return new RunRequest(this.scenarioId, this.seed, this.mode, this.limits, true, this.upgrades);
	}

	/**
	 * This run of a design stored upgraded, with what the upgrade changed (ADR-0139).
	 * @param changes what upgrading the design changed before it was stored
	 * @return the request
	 */
	public RunRequest withUpgrades(List<UpgradeChange> changes) {
		return new RunRequest(this.scenarioId, this.seed, this.mode, this.limits, this.reportsCpuQueues, changes);
	}

}
