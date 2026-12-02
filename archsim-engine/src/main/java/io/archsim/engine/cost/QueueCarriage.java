package io.archsim.engine.cost;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.IntPredicate;

import org.jspecify.annotations.Nullable;

import io.archsim.engine.report.ReportEdge;
import io.archsim.engine.report.ReportNode;
import io.archsim.engine.report.RunReport;
import io.archsim.model.component.queue.MessageQueueSpec;
import io.archsim.model.document.ArchitectureDocument;
import io.archsim.model.document.EdgeSpec;
import io.archsim.model.document.Fault;
import io.archsim.model.document.NodeSpec;

/**
 * The calls a queue carries at a load: those its consumers make, and those of the parts
 * they call, onwards (ADR-0118). A queue decouples them from the load: in the run's time
 * buckets at a load its consumers may be draining a backlog a burst left, or have fewer
 * messages to deliver because the queue was down, or stall behind a part that hangs. Each
 * message the queue accepts makes its calls whenever its consumers get to it, so a link
 * leaving a queue makes, at a load, the calls it made over the whole run for each message
 * the queue processed, for each message the queue accepts at the load: the publishes it
 * received less those it refused or dropped, in the load's buckets in which no fault of
 * the design acted on it, so neither its own outage nor its publishers' retries move
 * them, nor a publish limit or a full backlog that refuses them. A part's rate at the
 * load is its measured rate scaled by its links' calls so counted, against those measured
 * there, and the calls of its own links follow its rate, through queues as through other
 * parts; a part no queue feeds keeps its measured rate exactly. A queue whose consumers
 * cannot keep up with the messages it accepts at a load works flat out there: its links'
 * calls stand as measured.
 */
final class QueueCarriage {

	private final Map<String, NodeSpec> parts = new HashMap<>();

	private final Map<String, List<EdgeSpec>> into = new HashMap<>();

	private final Map<String, ReportNode> nodes = new HashMap<>();

	private final Map<String, ReportEdge> edges = new HashMap<>();

	private final List<Fault> faults;

	private final AtLoad load;

	private final Map<String, Double> measuredRates;

	private final List<@Nullable Double> times;

	private final double bucketS;

	private final Map<String, Double> rates = new HashMap<>();

	private QueueCarriage(ArchitectureDocument document, RunReport report, AtLoad load,
			Map<String, Double> measuredRates) {
		document.architecture().nodes().forEach((part) -> this.parts.put(part.id(), part));
		document.architecture()
			.edges()
			.forEach((edge) -> this.into.computeIfAbsent(edge.target(), (target) -> new ArrayList<>()).add(edge));
		report.nodes().forEach((node) -> this.nodes.put(node.id(), node));
		report.edges().forEach((edge) -> this.edges.put(edge.id(), edge));
		this.faults = document.workload().faults();
		this.load = load;
		this.measuredRates = measuredRates;
		this.times = report.timeseries().t();
		this.bucketS = report.timeseries().bucketS();
	}

	/**
	 * Each part's rate at a load, with the calls queues carry counted for the messages
	 * they accept at the load.
	 * @param document the design the run simulated, its faults included
	 * @param report the run's report
	 * @param load the run's figures at the load
	 * @param measuredRates each part's rate measured at the load, by its id
	 * @return each part's rate at the load, by its id, for the parts measured there
	 * @throws IllegalStateException when the design has a cycle, which no design that ran
	 * has (graph.cycle)
	 */
	static Map<String, Double> rates(ArchitectureDocument document, RunReport report, AtLoad load,
			Map<String, Double> measuredRates) {
		QueueCarriage carriage = new QueueCarriage(document, report, load, measuredRates);
		Map<String, Double> rates = new HashMap<>();
		for (String id : measuredRates.keySet()) {
			rates.put(id, carriage.rateOf(id, new HashSet<>()));
		}
		return rates;
	}

	// a part's rate at the load: as measured, scaled by its links' calls counted over
	// those measured (exactly as measured where none was recounted); the calls counted
	// where none was measured
	private double rateOf(String id, Set<String> visiting) {
		Double known = this.rates.get(id);
		if (known != null) {
			return known;
		}
		if (!visiting.add(id)) {
			throw new IllegalStateException("a design that ran has no cycle, but " + id + " is on one");
		}
		double seen = 0;
		double counted = 0;
		for (EdgeSpec link : this.into.getOrDefault(id, List.of())) {
			ReportEdge edge = this.edges.get(link.id());
			if (edge != null) {
				seen += this.load.calls(edge);
				counted += callsAt(link, edge, visiting);
			}
		}
		visiting.remove(id);
		double measured = this.measuredRates.getOrDefault(id, 0.0);
		double rate = measured;
		if (counted != seen) {
			rate = (seen > 0) ? measured * counted / seen : Math.max(measured, counted);
		}
		this.rates.put(id, rate);
		return rate;
	}

	// a link's calls at the load: for each message its queue accepts there, where it
	// leaves one whose consumers keep up; else as its part's rate there is counted
	private double callsAt(EdgeSpec link, ReportEdge edge, Set<String> visiting) {
		NodeSpec source = this.parts.get(link.source());
		ReportNode node = this.nodes.get(link.source());
		double measured = this.load.calls(edge);
		if (source == null || node == null) {
			return measured;
		}
		double rate = rateOf(source.id(), visiting);
		double sourceMeasured = this.measuredRates.getOrDefault(source.id(), 0.0);
		if (MessageQueueSpec.TYPE.equals(source.type())) {
			double messages = (sourceMeasured > 0) ? accepted(node) * rate / sourceMeasured : rate;
			return carried(edge, node, messages, measured);
		}
		if (rate == sourceMeasured) {
			return measured;
		}
		if (sourceMeasured > 0) {
			return measured * rate / sourceMeasured;
		}
		OptionalDouble perRequest = ratio(edge.attemptsTotal(), overRun(node.series("arrivalRps")));
		return perRequest.isPresent() ? perRequest.getAsDouble() * rate : measured;
	}

	// a link's calls out of a queue: for each message the queue accepts at the load, as
	// many as it made for each the queue processed over the whole run (those it accepted,
	// less those it dropped and those it held at the end), where the queue's consumers
	// keep up with those messages; as measured where they cannot
	private double carried(ReportEdge edge, ReportNode queue, double messages, double measured) {
		Long held = queue.summary().backlogAtEnd();
		double processed = overRun(queue.series("completedRps")) - overRun(queue.series("droppedRps"))
				- ((held != null) ? held : 0L);
		OptionalDouble perMessage = ratio(edge.attemptsTotal(), processed);
		Double capacity = queue.summary().capacityRps();
		boolean keepsUp = capacity != null && capacity >= messages;
		return (perMessage.isPresent() && keepsUp) ? perMessage.getAsDouble() * messages : measured;
	}

	// the messages a queue accepted a second at the load, counted when they arrived: the
	// publishes it received less those it refused and those it dropped, in the load's
	// buckets in which no fault acted on it, in all of them where one acted in each, and
	// its rate as measured where it has no figures
	private double accepted(ReportNode queue) {
		List<@Nullable Double> received = queue.series("arrivalRps");
		List<@Nullable Double> refused = queue.series("rejectedRps");
		List<@Nullable Double> dropped = queue.series("droppedRps");
		List<@Nullable Double> kept = new ArrayList<>();
		for (int bucket = 0; bucket < received.size(); bucket++) {
			kept.add(valueAt(received, bucket) - valueAt(refused, bucket) - valueAt(dropped, bucket));
		}
		OptionalDouble up = this.load.scaled(kept, (bucket) -> !faulted(queue.id(), bucket));
		if (up.isPresent()) {
			return up.getAsDouble();
		}
		return this.load.scaled(kept, (bucket) -> true).orElse(this.measuredRates.getOrDefault(queue.id(), 0.0));
	}

	// whether a fault of the design acted on a part in a bucket: one that targets it and
	// whose window overlaps the bucket
	private boolean faulted(String id, int bucket) {
		Double time = (bucket < this.times.size()) ? this.times.get(bucket) : null;
		if (time == null) {
			return false;
		}
		double start = time;
		double end = start + this.bucketS;
		return this.faults.stream().anyMatch((fault) -> fault.target().equals(id) && fault.overlaps(start, end));
	}

	// a count over the whole run, from its rate in each bucket
	private double overRun(List<@Nullable Double> series) {
		return series.stream().mapToDouble((rate) -> Objects.requireNonNullElse(rate, 0.0) * this.bucketS).sum();
	}

	private static OptionalDouble ratio(@Nullable Long calls, double over) {
		return (calls != null && over > 0) ? OptionalDouble.of(calls / over) : OptionalDouble.empty();
	}

	private static double valueAt(List<@Nullable Double> series, int bucket) {
		return (bucket < series.size()) ? Objects.requireNonNullElse(series.get(bucket), 0.0) : 0.0;
	}

	/**
	 * A run's figures at a load: in its time buckets at the load, scaled to it.
	 */
	interface AtLoad {

		/**
		 * A link's calls per second at the load.
		 * @param edge the link
		 * @return its calls per second, scaled to the load
		 */
		double calls(ReportEdge edge);

		/**
		 * A series' mean in the load's buckets that a test keeps, scaled to the load.
		 * @param series the series, a value a bucket; a gap reads as zero
		 * @param keep which buckets count, by their index
		 * @return the mean, scaled to the load; none where no bucket counts
		 */
		OptionalDouble scaled(List<@Nullable Double> series, IntPredicate keep);

	}

}
