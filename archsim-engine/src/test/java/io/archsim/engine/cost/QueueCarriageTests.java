package io.archsim.engine.cost;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.function.IntPredicate;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.report.ReportEdge;
import io.archsim.engine.report.RunReport;
import io.archsim.model.DesignDocuments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.within;

/**
 * The calls a queue carries, counted for the messages it accepts at the load (ADR-0118).
 * Each run lasts ten one-second buckets, all at the load, in which an API publishes 100
 * orders a second to a queue that accepts them all, and the queue's worker calls an
 * e-mail API once an order, unless a test changes it: each part's and link's rate at the
 * load is given as the cost measures it there, with the counts over the whole run the
 * rule reads.
 */
class QueueCarriageTests {

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private static final int BUCKETS = 10;

	private static final String ORDERS = "orders";

	private static final String WORKER = "worker";

	private static final String EMAIL = "email";

	private static final String SERVICE = "service";

	private static final String ARRIVALS = "arrivalRps";

	private static final String REFUSED = "rejectedRps";

	private static final String COMPLETED = "completedRps";

	private static final double EXACT = 1e-9;

	@Test
	void rates_aWorkerDrainingABacklogAtTheLoad_ratesItForTheMessagesTheQueueAccepts() {
		// it drains at 150 a second the 100 the queue accepts
		Map<String, Double> rates = pipeline(150, 200).rates();

		assertThat(rates.get(WORKER)).isCloseTo(100, within(EXACT));
	}

	@Test
	void rates_aPartTheWorkerCalls_followsTheWorkersRate() {
		Map<String, Double> rates = pipeline(150, 200).rates();

		assertThat(rates.get(EMAIL)).isCloseTo(100, within(EXACT));
	}

	@Test
	void rates_aQueueDownAtTheLoadWithARetryingPublisher_ratesItsWorkerAsWithoutTheOutage() {
		// down for three of the ten buckets, it refuses each publish three times
		Map<String, Double> rates = pipeline(70, 200).part(ORDERS, "message_queue", 160)
			.summary(ORDERS, "capacityRps", 200)
			.series(ORDERS, ARRIVALS, 100, 100, 100, 100, 100, 300, 300, 300, 100, 100)
			.series(ORDERS, REFUSED, 0, 0, 0, 0, 0, 300, 300, 300, 0, 0)
			.series(ORDERS, COMPLETED, 100, 100, 100, 100, 100, 0, 0, 0, 100, 100)
			.outage(ORDERS, 5, 3)
			.link("api", ORDERS, 160, 1600)
			.link(ORDERS, WORKER, 70, 700)
			.rates();

		assertThat(rates.get(WORKER)).isCloseTo(100, within(EXACT));
		assertThat(rates.get(EMAIL)).isCloseTo(100, within(EXACT));
	}

	@Test
	void rates_aPublishLimitBelowTheLoad_ratesTheWorkerForThePublishesTheQueueAccepts() {
		// a FIFO limit lets in 8 publishes a second of the 36 that the API's three
		// attempts make; the worker drains a backlog at 12
		Map<String, Double> rates = pipeline(12, 50).queue(ORDERS, 36, 50, 8)
			.link("api", ORDERS, 36, 360)
			.link(ORDERS, WORKER, 12, 80)
			.rates();

		assertThat(rates.get(WORKER)).isCloseTo(8, within(EXACT));
	}

	@Test
	void rates_aQueueItsWorkerCannotKeepUpWithAtTheLoad_leavesItsCallsAsMeasured() {
		// the worker can take 80 messages a second, and works flat out at them
		Map<String, Double> rates = pipeline(80, 80).rates();

		assertThat(rates.get(WORKER)).isCloseTo(80, within(EXACT));
		assertThat(rates.get(EMAIL)).isCloseTo(80, within(EXACT));
	}

	@Test
	void rates_aWorkerRedeliveredTo_ratesItForEachDelivery() {
		// 1,200 deliveries over the run for the queue's 1,000 messages
		Map<String, Double> rates = pipeline(150, 200).link(ORDERS, WORKER, 150, 1200).rates();

		assertThat(rates.get(WORKER)).isCloseTo(120, within(EXACT));
	}

	@Test
	void rates_messagesTheQueueDroppedOrStillHeld_areNotCountedAsProcessed() {
		// it drops 10 of the 100 it acknowledges each second, and holds 100 at the end
		Map<String, Double> rates = pipeline(150, 200).series(ORDERS, "droppedRps", each(10))
			.summary(ORDERS, "backlogAtEnd", 100)
			.link(ORDERS, WORKER, 150, 800)
			.rates();

		assertThat(rates.get(WORKER)).isCloseTo(90, within(EXACT));
	}

	@Test
	void rates_aPartCalledDirectlyAndThroughTheQueue_addsTheDirectCallsAsMeasured() {
		// the API calls the e-mail API once a request too: 100 calls beside the
		// worker's 150
		Map<String, Double> rates = pipeline(150, 200).part(EMAIL, "external_api", 250)
			.link("api", EMAIL, 100, 1000)
			.rates();

		assertThat(rates.get(EMAIL)).isCloseTo(200, within(EXACT));
	}

	@Test
	void rates_aChainOfQueues_carriesEachQueuesMessages() {
		// the worker publishes a receipt an order to a second queue, which accepts the
		// 150 a second it drains at, and whose mailer is delivered each receipt 1.2 times
		Map<String, Double> rates = pipeline(150, 200).queue("receipts", 150, 500, 150)
			.part("mailer", SERVICE, 180)
			.link(WORKER, "receipts", 150, 1500)
			.link("receipts", "mailer", 180, 1800)
			.rates();

		assertThat(rates.get("receipts")).isCloseTo(100, within(EXACT));
		assertThat(rates.get("mailer")).isCloseTo(120, within(EXACT));
	}

	@Test
	void rates_twoQueuesFeedingOnePart_addTheirMessages() {
		// a refunds queue accepts 50 messages a second, and the worker drains 100 a
		// second of them beside its 200 orders
		Map<String, Double> rates = pipeline(200, 400).part(WORKER, SERVICE, 300)
			.queue("refunds", 50, 400, 50)
			.link("api", "refunds", 50, 500)
			.link("refunds", WORKER, 100, 500)
			.rates();

		assertThat(rates.get(WORKER)).isCloseTo(150, within(EXACT));
	}

	@Test
	void rates_aWorkerStalledAtTheLoad_callsOnForEachRequestAsOverTheRun() {
		// the worker measured nothing at the load; over the run it made two e-mail
		// calls for each of its 1,000 requests
		Map<String, Double> rates = pipeline(0, 200).series(WORKER, ARRIVALS, each(100))
			.link(WORKER, EMAIL, 0, 2000)
			.rates();

		assertThat(rates.get(WORKER)).isCloseTo(100, within(EXACT));
		assertThat(rates.get(EMAIL)).isCloseTo(200, within(EXACT));
	}

	@Test
	void rates_aPartNoQueueFeeds_keepsItsMeasuredRateExactly() {
		// rates that scaled by 0.1 ÷ 0.1 come back as 0.6999999999999998
		Map<String, Double> rates = new Run().part("api", SERVICE, 0.1)
			.part("db", "database", 0.7)
			.link("api", "db", 0.7, 70)
			.rates();

		assertThat(rates.get("db")).isEqualTo(0.7);
	}

	@Test
	void rates_aDesignWithACycle_isRefused() {
		Run run = pipeline(150, 200).link(EMAIL, WORKER, 0, 0);

		assertThatIllegalStateException().isThrownBy(run::rates).withMessageContaining("cycle");
	}

	/**
	 * The API, the orders queue, its worker and the e-mail API, with the worker and the
	 * e-mail API measured at the same rate at the load.
	 * @param worker the worker's rate measured at the load
	 * @param capacity the messages a second the worker can take
	 * @return the run
	 */
	private static Run pipeline(double worker, double capacity) {
		return new Run().part("api", SERVICE, 100)
			.queue(ORDERS, 100, capacity, 100)
			.part(WORKER, SERVICE, worker)
			.part(EMAIL, "external_api", worker)
			.link("api", ORDERS, 100, 1000)
			.link(ORDERS, WORKER, worker, 1000)
			.link(WORKER, EMAIL, worker, 1000);
	}

	// a value in each of the run's buckets
	private static double[] each(double value) {
		double[] values = new double[BUCKETS];
		Arrays.fill(values, value);
		return values;
	}

	/**
	 * A design and its run's report: each part with its rate at the load, each link with
	 * its calls there and over the whole run, and the series the rule reads.
	 */
	private static final class Run {

		private final Map<String, ObjectNode> parts = new LinkedHashMap<>();

		private final Map<String, ObjectNode> nodes = new LinkedHashMap<>();

		private final Map<String, ObjectNode> edges = new LinkedHashMap<>();

		private final ArrayNode faults = NODES.arrayNode();

		private final Map<String, Double> rates = new HashMap<>();

		private final Map<String, Double> calls = new HashMap<>();

		// a part, or a new rate for one, with no series
		Run part(String id, String type, double rate) {
			this.parts.put(id, NODES.objectNode().put("id", id).put("type", type));
			ObjectNode node = NODES.objectNode().put("id", id).put("type", type).put("category", type).put("label", id);
			node.putObject("summary").put("arrivalRps", rate);
			node.putObject("timeseries");
			this.nodes.put(id, node);
			this.rates.put(id, rate);
			return this;
		}

		// a queue that receives publishes at a rate in each bucket and accepts some of
		// them, all of those processed
		Run queue(String id, double rate, double capacity, double accepted) {
			return part(id, "message_queue", rate).summary(id, "capacityRps", capacity)
				.summary(id, "backlogAtEnd", 0)
				.series(id, ARRIVALS, each(rate))
				.series(id, REFUSED, each(rate - accepted))
				.series(id, COMPLETED, each(accepted));
		}

		Run summary(String id, String name, double value) {
			((ObjectNode) node(id).get("summary")).put(name, value);
			return this;
		}

		Run summary(String id, String name, long count) {
			((ObjectNode) node(id).get("summary")).put(name, count);
			return this;
		}

		Run series(String id, String name, double... values) {
			ArrayNode series = ((ObjectNode) node(id).get("timeseries")).putArray(name);
			Arrays.stream(values).forEach(series::add);
			return this;
		}

		// a fault that takes a part down
		Run outage(String target, double startS, double durationS) {
			this.faults.addObject()
				.put("id", target + "-down")
				.put("kind", "outage")
				.put("target", target)
				.put("startS", startS)
				.put("durationS", durationS);
			return this;
		}

		// a link, or new figures for one
		Run link(String source, String target, double rate, long overRun) {
			String id = source + "-" + target;
			this.edges.put(id,
					NODES.objectNode()
						.put("id", id)
						.put("source", source)
						.put("target", target)
						.put("callRps", rate)
						.put("attemptsTotal", overRun));
			this.calls.put(id, rate);
			return this;
		}

		Map<String, Double> rates() {
			return QueueCarriage.rates(DesignDocuments.parse(design()), RunReport.read(report()),
					new AllBuckets(this.calls), this.rates);
		}

		private ObjectNode node(String id) {
			return Objects.requireNonNull(this.nodes.get(id), id);
		}

		private ObjectNode design() {
			ObjectNode design = NODES.objectNode().put("schemaVersion", "1.11").put("kind", "archsim.architecture");
			design.putObject("metadata").put("name", ORDERS);
			ObjectNode architecture = design.putObject("architecture");
			architecture.putArray("nodes").addAll(this.parts.values());
			ArrayNode links = architecture.putArray("edges");
			this.edges.values()
				.forEach((edge) -> links.addObject()
					.put("id", edge.get("id").stringValue())
					.put("source", edge.get("source").stringValue())
					.put("target", edge.get("target").stringValue()));
			design.putObject("workload").put("rps", 100).set("faults", this.faults);
			return design;
		}

		private ObjectNode report() {
			ObjectNode report = NODES.objectNode();
			ObjectNode summary = report.putObject("summary").put("offeredRps", 100);
			summary.putObject("latencyMs");
			summary.putArray("failureBreakdown");
			report.putArray("nodes").addAll(this.nodes.values());
			report.putArray("edges").addAll(this.edges.values());
			report.putArray("findings");
			report.putObject("provenance").put("resultDigest", "f");
			ObjectNode timeseries = report.putObject("timeseries").put("bucketS", 1.0);
			ArrayNode times = timeseries.putArray("t");
			ArrayNode offered = timeseries.putArray("offeredRps");
			for (int bucket = 0; bucket < BUCKETS; bucket++) {
				times.add(bucket);
				offered.add(100);
			}
			report.putObject("window").put("warmupS", 0.0).put("durationS", BUCKETS).put("measuredS", BUCKETS);
			return report;
		}

	}

	/**
	 * The run's figures at the load: every bucket is at it, at the load's rate.
	 *
	 * @param calls each link's calls at the load, by its id
	 */
	private record AllBuckets(Map<String, Double> calls) implements QueueCarriage.AtLoad {

		@Override
		public double calls(ReportEdge edge) {
			return this.calls.getOrDefault(edge.id(), 0.0);
		}

		@Override
		public OptionalDouble scaled(List<@Nullable Double> series, IntPredicate keep) {
			double sum = 0;
			int counted = 0;
			for (int bucket = 0; bucket < Math.min(BUCKETS, series.size()); bucket++) {
				if (keep.test(bucket)) {
					sum += Objects.requireNonNullElse(series.get(bucket), 0.0);
					counted++;
				}
			}
			return (counted > 0) ? OptionalDouble.of(sum / counted) : OptionalDouble.empty();
		}

	}

}
