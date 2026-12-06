package io.archsim.engine.simulator;

import java.util.Set;
import java.util.function.LongSupplier;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.host.SiblingSpeeds;
import io.archsim.engine.report.RunReport;
import io.archsim.engine.reporting.CpuQueues;
import io.archsim.engine.reporting.ReportWriter;
import io.archsim.engine.reporting.SimulatedRun;
import io.archsim.engine.run.PreparedRun;
import io.archsim.engine.run.RunPreparer;
import io.archsim.engine.simulation.Stationarity;
import io.archsim.engine.simulation.SteadyState;
import io.archsim.model.component.ComponentRegistry;
import io.archsim.model.pricing.PriceSnapshots;

/**
 * Simulates a design and writes its report, as the Python engine's {@code run_simulation}
 * did: the run prepared (resolved, sized, validated), simulated, and its report written;
 * or, for a quick check, answered from a steady sample when it can be. It keeps nothing
 * between runs, so one simulator is safe to share between threads, each simulating a run
 * of its own.
 */
public final class Simulator {

	private final ComponentRegistry registry;

	private final RunPreparer preparer;

	private final ReportWriter writer;

	private final LongSupplier clock;

	private final SiblingSpeeds siblingSpeeds;

	/**
	 * A simulator.
	 * @param registry the component types
	 * @param prices the price snapshots a design's prices are pinned to
	 */
	public Simulator(ComponentRegistry registry, PriceSnapshots prices) {
		this(registry, prices, System::nanoTime);
	}

	/**
	 * A simulator that reads the wall clock from {@code clock}.
	 * @param registry the component types
	 * @param prices the price snapshots a design's prices are pinned to
	 * @param clock the wall clock, in nanoseconds, as {@link System#nanoTime()} reads it
	 */
	Simulator(ComponentRegistry registry, PriceSnapshots prices, LongSupplier clock) {
		this.registry = registry;
		this.preparer = new RunPreparer(registry, prices);
		this.writer = new ReportWriter(registry, prices);
		this.clock = clock;
		this.siblingSpeeds = new SiblingSpeeds(prices);
	}

	/**
	 * Simulates a design as asked. A quick check of a steady load that runs much longer
	 * than it takes to settle simulates its warm-up and a steady sample, and answers from
	 * the sample when its halves agree; the report's {@code simulationMode} says so, or
	 * why the whole run was simulated instead. Everything the request simulates, a quick
	 * check's sample and the whole run after it, shares its wall-clock limit and its
	 * event budget (ADR-0120), and the report's {@code provenance.wallSeconds} counts
	 * from the request's start.
	 * @param document the design
	 * @param request the scenario, seed, mode and limits, and whether to report the
	 * parts' CPU queues
	 * @return the run's report ({@link ReportWriter})
	 * @throws io.archsim.model.issue.DocumentInvalidException when the design is invalid,
	 * asks for an unknown scenario, or the seed is out of range
	 * @throws io.archsim.engine.run.SimulationLimitException when the run would generate
	 * more requests than its limit, or goes past its event budget, its calls in flight or
	 * its wall-clock limit
	 */
	public ObjectNode run(JsonNode document, RunRequest request) {
		return run(document, request, RunObserver.NONE);
	}

	/**
	 * Simulates a design as asked, telling {@code observer} how far it has got and
	 * stopping when it asks ({@link RunObserver}); else as
	 * {@link #run(JsonNode, RunRequest)}.
	 * @param document the design
	 * @param request the scenario, seed, mode and limits, and whether to report the
	 * parts' CPU queues
	 * @param observer whoever waits for the run
	 * @return the run's report ({@link ReportWriter})
	 * @throws io.archsim.model.issue.DocumentInvalidException when the design is invalid,
	 * asks for an unknown scenario, or the seed is out of range
	 * @throws io.archsim.engine.run.SimulationLimitException when the run would generate
	 * more requests than its limit, or goes past its event budget, its calls in flight or
	 * its wall-clock limit
	 * @throws SimulationCancelledException when {@code observer} asks it to stop
	 */
	public ObjectNode run(JsonNode document, RunRequest request, RunObserver observer) {
		RunBudget budget = new RunBudget(request.limits(), this.clock);
		if (request.mode() == SimulationMode.SAMPLED) {
			return runSampled(document, request, observer, budget);
		}
		return runWhole(document, request, observer, budget);
	}

	private ObjectNode runWhole(JsonNode document, RunRequest request, RunObserver observer, RunBudget budget) {
		PreparedRun prepared = prepare(document, request);
		SimulatedRun run = new RunSimulation(this.registry, prepared, budget, observer).simulate();
		ObjectNode report = this.writer.write(run, budget.elapsedS());
		if (request.reportsCpuQueues()) {
			CpuQueues.write(report, run);
		}
		observer.progress(1.0);
		return report;
	}

	// the warm-up and a steady sample simulated whole, answering for the run when the
	// sample is steady; else the run simulated whole, saying why
	private ObjectNode runSampled(JsonNode document, RunRequest request, RunObserver observer, RunBudget budget) {
		PreparedRun prepared = prepare(document, request);
		Double simulatedS = prepared.quickCheck().simulatedS();
		if (simulatedS == null) {
			return runWhole(document, request, observer, budget);
		}
		// a sibling speed the run's resolution wrote is left for the sample's to write
		// again, so the sample's report says why its parts' vCPUs counted as they did
		Set<String> written = this.siblingSpeeds.writtenIn(prepared.document(), prepared.resolved());
		// the shortened design is current: what upgrading the run's design changed goes
		// with it, so the sample's report notes it
		ObjectNode sample = runWhole(Sampling.shortened(prepared.resolved(), simulatedS, written),
				RunRequest.of(null).withLimits(request.limits()).withUpgrades(prepared.upgrades()), observer, budget);
		SteadyState steady = Stationarity.judge(RunReport.read(sample), prepared.resolved().workload().durationS());
		if (!steady.reached()) {
			ObjectNode full = runWhole(document, request, observer, budget);
			full.set("simulationMode", Sampling.wholeInstead(prepared.resolved().workload(), simulatedS, steady));
			return full;
		}
		return Sampling.answer(sample, prepared, simulatedS, steady);
	}

	// the run prepared, with what upgrading its design changed before the request
	private PreparedRun prepare(JsonNode document, RunRequest request) {
		return this.preparer.prepare(document, request.scenarioId(), request.limits(), request.seed())
			.withUpgradesBefore(request.upgrades());
	}

}
