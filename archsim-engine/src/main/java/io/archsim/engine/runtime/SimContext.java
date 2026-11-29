package io.archsim.engine.runtime;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.DoubleUnaryOperator;

import org.jspecify.annotations.Nullable;

import io.archsim.engine.host.HostMachine;
import io.archsim.engine.host.HostSpeeds;
import io.archsim.engine.kernel.Simulation;
import io.archsim.engine.metrics.Timeline;
import io.archsim.engine.random.PythonRandom;
import io.archsim.engine.random.RandomStreams;
import io.archsim.model.document.Fault;
import io.archsim.model.document.FaultKind;
import io.archsim.model.document.HostSpec;
import io.archsim.model.document.Workload;

/**
 * Everything a part needs during a run: the clock, the random streams, the other parts
 * and the links between them, the planned faults, the calls on the wire and the sampled
 * requests' traces.
 */
public final class SimContext {

	private final Simulation simulation;

	private final RandomStreams streams;

	private final Timeline timeline;

	private final Workload workload;

	private final Faults faults;

	private final Map<String, RuntimeComponent> components = new LinkedHashMap<>();

	private final Map<String, EdgeRuntime> edges = new LinkedHashMap<>();

	private final Map<String, List<EdgeRuntime>> outEdges = new HashMap<>();

	private final List<TracedRequest> traces = new ArrayList<>();

	private final Calls calls = new Calls(this);

	private final MessageLosses messageLosses = new MessageLosses();

	private @Nullable SharedHost host;

	private List<String> clusterIds = List.of();

	private int inTransit;

	/**
	 * A run's context, with no part or link yet.
	 * @param simulation the run's clock
	 * @param streams the run's random streams
	 * @param timeline the run's timeline
	 * @param workload the run's workload, with the faults planned for it
	 */
	public SimContext(Simulation simulation, RandomStreams streams, Timeline timeline, Workload workload) {
		this.simulation = simulation;
		this.streams = streams;
		this.timeline = timeline;
		this.workload = workload;
		this.faults = new Faults(workload.faults());
	}

	/**
	 * Puts the run on the design's host machine, which every part with a CPU size shares,
	 * before the parts are added.
	 * @param spec the host
	 * @param rateAt the clients' offered rate, in requests per second, at a time in
	 * seconds
	 * @throws IllegalStateException once parts were added, which would run without it
	 */
	public void useHost(HostSpec spec, DoubleUnaryOperator rateAt) {
		if (!this.components.isEmpty()) {
			throw new IllegalStateException("a run is put on its host before its parts are added");
		}
		this.host = new SharedHost(this.simulation, HostMachine.of(spec), this.timeline, rateAt);
	}

	/**
	 * Names the design's Kubernetes clusters before the parts are added, so each service
	 * on Kubernetes finds its cluster as it is built.
	 * @param ids the clusters' ids, in the design's order
	 * @throws IllegalStateException once parts were added, which were built without them
	 */
	public void useClusters(List<String> ids) {
		if (!this.components.isEmpty()) {
			throw new IllegalStateException("a run names its clusters before its parts are added");
		}
		this.clusterIds = List.copyOf(ids);
	}

	/**
	 * The design's Kubernetes clusters.
	 * @return their ids, in the design's order; none when it has none
	 */
	public List<String> clusterIds() {
		return this.clusterIds;
	}

	/**
	 * Ends every part's time series, then the host's, at the end of the run.
	 * @param end when the run stopped
	 */
	public void finish(double end) {
		this.components.values().forEach((component) -> component.finish(end));
		if (this.host != null) {
			this.host.finish(end);
		}
	}

	/**
	 * The design's host machine.
	 * @return the host; empty when the design has none
	 */
	public Optional<SharedHost> host() {
		return Optional.ofNullable(this.host);
	}

	/**
	 * The machine one instance's CPU work runs on: the design's host, else the instance's
	 * own hyperthreads, else full cores.
	 * @param cores the instance's vCPU; {@code null} when its CPU is not modelled
	 * @param siblingSpeed the speed of a vCPU whose sibling is busy too, if set
	 * @return the machine
	 */
	public CpuMachine machineFor(@Nullable Double cores, @Nullable Double siblingSpeed) {
		if (cores == null) {
			return FullCores.INSTANCE;
		}
		if (this.host != null) {
			return this.host;
		}
		if (siblingSpeed == null || !HostSpeeds.runsOnOwnHyperthreads(cores, siblingSpeed)) {
			return FullCores.INSTANCE;
		}
		return new OwnHyperthreads(HostMachine.ownHyperthreads(cores, siblingSpeed));
	}

	/**
	 * Adds a link, after the links added before it.
	 * @param edge the link
	 */
	public void addEdge(EdgeRuntime edge) {
		this.edges.put(edge.id(), edge);
		this.outEdges.computeIfAbsent(edge.sourceId(), (ignored) -> new ArrayList<>()).add(edge);
	}

	/**
	 * Adds a part, after the parts added before it.
	 * @param component the part
	 */
	public void addComponent(RuntimeComponent component) {
		this.components.put(component.id(), component);
	}

	/**
	 * A named random stream of the run.
	 * @param name such as {@code node:db:service}
	 * @return a new generator at the start of the stream
	 */
	public PythonRandom stream(String name) {
		return this.streams.stream(name);
	}

	/**
	 * The fault of a kind planned on a target now.
	 * @param kind the kind
	 * @param target the part's or link's id
	 * @return the fault, empty when none is active
	 */
	public Optional<Fault> fault(FaultKind kind, String target) {
		return this.faults.active(kind, target, this.simulation.now());
	}

	/**
	 * The calls between parts in flight: sent and not yet answered, a call its caller
	 * gave up on included, each until its answer is back.
	 * @return how many
	 */
	public int callsInFlight() {
		return this.inTransit;
	}

	/**
	 * Whether nothing is in flight anywhere: no call on the wire, no request at a part
	 * and no background work (timers do not count).
	 * @return {@code true} when idle
	 */
	public boolean idle() {
		if (this.inTransit != 0) {
			return false;
		}
		return this.components.values()
			.stream()
			.allMatch((component) -> component.metrics().inflight().value() == 0 && !component.backgroundBusy());
	}

	/**
	 * Keeps a sampled request's trace for the report.
	 * @param trace the trace
	 */
	public void trace(TracedRequest trace) {
		this.traces.add(trace);
	}

	public Simulation simulation() {
		return this.simulation;
	}

	public Timeline timeline() {
		return this.timeline;
	}

	public Workload workload() {
		return this.workload;
	}

	/**
	 * What the run's measured requests lost of their messages (ADR-0084).
	 * @return the tally of the lost messages and of the requests that succeeded but lost
	 * one
	 */
	public MessageLosses messageLosses() {
		return this.messageLosses;
	}

	public Calls calls() {
		return this.calls;
	}

	/**
	 * A part.
	 * @param id its id
	 * @return the part
	 * @throws NullPointerException for a part the run does not have
	 */
	public RuntimeComponent component(String id) {
		return Objects.requireNonNull(this.components.get(id), id);
	}

	/**
	 * The parts, in the design's order.
	 * @return the parts
	 */
	public Collection<RuntimeComponent> components() {
		return Collections.unmodifiableCollection(this.components.values());
	}

	/**
	 * A link.
	 * @param id its id
	 * @return the link
	 * @throws NullPointerException for a link the run does not have
	 */
	public EdgeRuntime edge(String id) {
		return Objects.requireNonNull(this.edges.get(id), id);
	}

	/**
	 * The sampled requests' traces, in the order their clients finished with them.
	 * @return the traces
	 */
	public List<TracedRequest> traces() {
		return Collections.unmodifiableList(this.traces);
	}

	/**
	 * A part's links out of one of its ports.
	 * @param nodeId the part
	 * @param port the port, such as {@code out}
	 * @return the links, in the design's order
	 */
	public List<EdgeRuntime> outEdges(String nodeId, String port) {
		return this.outEdges.getOrDefault(nodeId, List.of())
			.stream()
			.filter((edge) -> edge.sourcePort().equals(port))
			.toList();
	}

	void enterTransit() {
		this.inTransit++;
	}

	void leaveTransit() {
		this.inTransit--;
	}

}
