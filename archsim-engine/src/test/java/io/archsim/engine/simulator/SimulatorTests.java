package io.archsim.engine.simulator;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.Timeout.ThreadMode;
import tools.jackson.databind.JsonNode;

import io.archsim.engine.run.SimulationLimitException;
import io.archsim.engine.simulation.SimulationLimits;
import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.issue.DocumentInvalidException;
import io.archsim.model.pricing.PriceSnapshots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * What the recorded cases cannot show: a run stopped by its wall-clock limit, at the
 * simulated time the Python engine stops it (its message taken from the frozen engine
 * with a limit of 0 s); a run stopped by its event limit or its limit of calls in flight
 * (ADR-0120), at the same check whatever the clock says; a quick check whose sample is
 * not steady, which simulates the whole run within the same limits and reports the time
 * both took, and one of a part falling behind after a long warm-up, whose sample's queue
 * would add to the wait by the end of the run (ADR-0134); and a design with a number that
 * is not finite refused before anything is simulated. {@code SimulationCasesTests} checks
 * the reports.
 */
class SimulatorTests {

	private static final long NANOS_PER_SECOND = 1_000_000_000L;

	/** Long for a refusal, which takes milliseconds; short for a run that never ends. */
	private static final long REFUSED_WITHIN_S = 30;

	private static final RunRequest NO_TIME = RunRequest.of(null).withLimits(new SimulationLimits(2_000_000, 0.0));

	private static final SimulationLimits UNLIMITED_TIME = new SimulationLimits(2_000_000, Double.POSITIVE_INFINITY);

	/**
	 * The recorded quick check whose sample is not steady, so the run is simulated whole.
	 */
	private static final String NOT_STEADY = "aSampleNotSteadySoTheRunIsSimulatedWhole";

	// each look at the clock finds a second gone
	private final AtomicLong nanos = new AtomicLong();

	private final Simulator simulator = new Simulator(StandardComponents.registry(), PriceSnapshots.shipped(),
			() -> this.nanos.getAndAdd(NANOS_PER_SECOND));

	// refused when the design is read, in milliseconds: read as a number, such a time
	// made the rate NaN, and no comparison with NaN ended the arrival loop
	@Test
	@Timeout(value = REFUSED_WITHIN_S, threadMode = ThreadMode.SEPARATE_THREAD)
	void run_aTraceTimeThatIsNotANumber_isRefusedBeforeItRuns() {
		JsonNode design = SmallDesigns.clientsCallingAnApi("""
				{"seed": 7, "warmupS": 1, "durationS": 10,
				 "pattern": {"kind": "trace", "points": [[0, 50], ["nan", 50]]}}""");

		assertThatExceptionOfType(DocumentInvalidException.class)
			.isThrownBy(() -> this.simulator.run(design, RunRequest.of(null)));
	}

	@Test
	void run_pastItsWallClockLimitInABusyChunk_isStoppedAfterAFewThousandEvents() {
		// the first 3 s chunk holds 3,000 requests: the check after 4,096 events stops it
		JsonNode design = SmallDesigns.clientsCallingAnApi(SmallDesigns.BUSY);

		assertThatExceptionOfType(SimulationLimitException.class).isThrownBy(() -> this.simulator.run(design, NO_TIME))
			.withMessage("Simulation exceeded the wall-clock limit of 0 s at simulated time 0.4 s. "
					+ "Reduce RPS, duration, fan-out or model size.");
	}

	@Test
	void run_pastItsEventLimit_isStoppedAtTheSameEventWhateverTheClockSays() {
		// the busy chunk's check after 4,096 events finds the 4,000 allowed spent
		JsonNode design = SmallDesigns.clientsCallingAnApi(SmallDesigns.BUSY);
		RunRequest request = RunRequest.of(null)
			.withLimits(new SimulationLimits(2_000_000, Double.POSITIVE_INFINITY, 4_000, 200_000));

		assertThatExceptionOfType(SimulationLimitException.class).isThrownBy(() -> this.simulator.run(design, request))
			.withMessage("Simulation exceeded the limit of 4,000 events at simulated time 0.4 s. "
					+ "Reduce RPS, duration, fan-out or model size.");
	}

	@Test
	void run_pastItsEventLimitAndItsWallClockLimit_namesTheEventLimit() {
		// the limit every machine reaches at the same event is checked before the clock
		JsonNode design = SmallDesigns.clientsCallingAnApi(SmallDesigns.BUSY);
		RunRequest request = RunRequest.of(null).withLimits(new SimulationLimits(2_000_000, 0.0, 4_000, 200_000));

		assertThatExceptionOfType(SimulationLimitException.class).isThrownBy(() -> this.simulator.run(design, request))
			.withMessageStartingWith("Simulation exceeded the limit of 4,000 events");
	}

	@Test
	void run_pastItsLimitOfCallsInFlight_isStoppedAtTheCheckThatFindsThem() {
		// 1,000 requests a second to an API that answers in 20 ms keep about 20 calls in
		// flight; the check after 4,096 events finds more than the 10 allowed
		JsonNode design = SmallDesigns.clientsCallingAnApi(SmallDesigns.BUSY);
		RunRequest request = RunRequest.of(null)
			.withLimits(new SimulationLimits(2_000_000, Double.POSITIVE_INFINITY, Long.MAX_VALUE, 10));

		assertThatExceptionOfType(SimulationLimitException.class).isThrownBy(() -> this.simulator.run(design, request))
			.withMessage("Simulation exceeded the limit of 10 calls in flight at simulated time 0.4 s. "
					+ "Reduce RPS or fan-out, or bound what a slow part holds with timeouts, bounded queues or "
					+ "more capacity.");
	}

	@Test
	void run_pastItsLimitOfCallsInFlightAndItsWallClockLimit_namesTheCallsInFlight() {
		// the calls in flight, counted as the events are, are checked before the clock
		JsonNode design = SmallDesigns.clientsCallingAnApi(SmallDesigns.BUSY);
		RunRequest request = RunRequest.of(null).withLimits(new SimulationLimits(2_000_000, 0.0, Long.MAX_VALUE, 10));

		assertThatExceptionOfType(SimulationLimitException.class).isThrownBy(() -> this.simulator.run(design, request))
			.withMessageStartingWith("Simulation exceeded the limit of 10 calls in flight");
	}

	@Test
	void run_aQuickCheckWhoseSampleIsNotSteady_isStoppedByAnEventLimitItsWholeRunKeepsWithin() {
		// the sample's events and the whole run's share one limit, as their time does
		JsonNode recorded = recorded(NOT_STEADY);
		RunRequest quickCheck = SimulationCases.request(recorded).withLimits(UNLIMITED_TIME);
		long wholeRunEvents = this.simulator.run(recorded.get("design"), quickCheck.withMode(SimulationMode.FULL))
			.at("/provenance/eventsProcessed")
			.longValue();
		SimulationLimits limitOfTheWholeRunsEvents = new SimulationLimits(UNLIMITED_TIME.maxRequests(),
				UNLIMITED_TIME.maxWallSeconds(), wholeRunEvents, UNLIMITED_TIME.maxInFlight());

		assertThatExceptionOfType(SimulationLimitException.class)
			.isThrownBy(
					() -> this.simulator.run(recorded.get("design"), quickCheck.withLimits(limitOfTheWholeRunsEvents)))
			.withMessageStartingWith("Simulation exceeded the limit of "
					+ String.format(Locale.ROOT, "%,d", wholeRunEvents) + " events at simulated time ");
	}

	@Test
	void run_pastItsWallClockLimitInAQuietChunk_isStoppedAtTheChunksEnd() {
		JsonNode design = SmallDesigns.clientsCallingAnApi(SmallDesigns.QUIET);

		assertThatExceptionOfType(SimulationLimitException.class).isThrownBy(() -> this.simulator.run(design, NO_TIME))
			.withMessage("Simulation exceeded the wall-clock limit of 0 s at simulated time 3.0 s. "
					+ "Reduce RPS, duration, fan-out or model size.");
	}

	@Test
	void run_aQuickCheckWhoseSampleIsNotSteady_isStoppedByALimitItsWholeRunKeepsWithin() {
		JsonNode recorded = recorded(NOT_STEADY);
		RunRequest quickCheck = SimulationCases.request(recorded).withLimits(UNLIMITED_TIME);
		double wholeRunS = wallSeconds(
				this.simulator.run(recorded.get("design"), quickCheck.withMode(SimulationMode.FULL)));

		assertThatExceptionOfType(SimulationLimitException.class)
			.isThrownBy(() -> this.simulator.run(recorded.get("design"),
					quickCheck.withLimits(new SimulationLimits(UNLIMITED_TIME.maxRequests(), wholeRunS))));
	}

	@Test
	void run_aQuickCheckWhoseSampleIsNotSteady_reportsTheSampleInItsWallSeconds() {
		JsonNode recorded = recorded(NOT_STEADY);
		RunRequest quickCheck = SimulationCases.request(recorded).withLimits(UNLIMITED_TIME);
		double wholeRunS = wallSeconds(
				this.simulator.run(recorded.get("design"), quickCheck.withMode(SimulationMode.FULL)));

		double quickCheckS = wallSeconds(this.simulator.run(recorded.get("design"), quickCheck));

		assertThat(quickCheckS).isGreaterThan(wholeRunS);
	}

	@Test
	void run_aQuickCheckPastItsWallClockLimit_isStoppedInItsSample() {
		JsonNode design = SmallDesigns.clientsCallingAnApi("""
				{"seed": 7, "warmupS": 2, "durationS": 30, "rps": 5000, "arrivalProcess": "deterministic"}""");

		assertThatExceptionOfType(SimulationLimitException.class)
			.isThrownBy(() -> this.simulator.run(design, NO_TIME.withMode(SimulationMode.SAMPLED)))
			.withMessage("Simulation exceeded the wall-clock limit of 0 s at simulated time 0.1 s. "
					+ "Reduce RPS, duration, fan-out or model size.");
	}

	@Test
	void run_aQuickCheckOfAServiceFallingBehindAfterALongWarmUp_simulatesTheWholeRun() {
		// the sample's halves agree, so only the wait its queue adds by the run's end
		// finds it
		JsonNode report = this.simulator.run(SmallDesigns.clientsCallingAServiceFallingBehind(),
				RunRequest.of(null).withLimits(UNLIMITED_TIME).withMode(SimulationMode.SAMPLED));

		assertThat(report.at("/simulationMode/kind").stringValue()).isEqualTo("full");
		assertThat(report.at("/simulationMode/checks/growing")).hasToString("[\"api.queueMean\"]");
	}

	private static JsonNode recorded(String name) {
		return SimulationCases.recorded()
			.stream()
			.filter((recorded) -> name.equals(recorded.get("name").stringValue()))
			.findFirst()
			.orElseThrow();
	}

	private static double wallSeconds(JsonNode report) {
		return report.path("provenance").path("wallSeconds").doubleValue();
	}

}
