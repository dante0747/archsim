package io.archsim.engine.generated;

import java.util.List;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.sweep.SweepAnalysis;
import io.archsim.engine.sweep.SweepRow;
import io.archsim.model.codec.RecordCodec;
import io.archsim.model.document.Objectives;

/**
 * The breaking-point cases the web app's sweep analysis is held to (ADR-0119): each a
 * sweep's completed steps and the design's objectives, with what the engine's
 * {@link SweepAnalysis} reads from them, its knee, its saturation, the heaviest step
 * within the objectives, the part that saturates and the verdict.
 */
final class SweepCases {

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private static final Objectives P95 = new Objectives(100.0, null, null, null, null);

	private static final Objectives P95_300 = new Objectives(300.0, null, null, null, null);

	private static final Objectives P99 = new Objectives(null, 200.0, null, null, null);

	private static final Objectives AVAILABILITY = new Objectives(null, null, 0.99, null, null);

	private static final Objectives P95_AND_AVAILABILITY = new Objectives(100.0, null, 0.99, null, null);

	private static final Objectives DEFAULTS = new Objectives(300.0, null, 0.999, null, null);

	private static final Objectives MESSAGE_AGE = new Objectives(null, null, null, null, 1000.0);

	private static final Objectives NO_AVAILABILITY = new Objectives(null, null, 0.0, null, null);

	private static final String API = "API";

	private SweepCases() {
	}

	/**
	 * The cases, each with the engine's reading of it.
	 * @return the cases, in order
	 */
	static ArrayNode all() {
		ArrayNode cases = NODES.arrayNode();
		knees(cases);
		queues(cases);
		saturations(cases);
		return cases;
	}

	// where the knee lies, and how it is found
	private static void knees(ArrayNode cases) {
		add(cases, "a knee where the p95 crosses its objective", P95,
				List.of(row(100, 100.0, 50.0, 1.0), row(200, 200.0, 150.0, 1.0)));
		add(cases, "a knee where the p99 crosses its objective", P99,
				List.of(p99(row(100, 100.0, 50.0, 1.0), 120.0), p99(row(200, 200.0, 90.0, 1.0), 280.0)));
		add(cases, "a knee where the success rate crosses the availability", AVAILABILITY,
				List.of(row(100, 100.0, 50.0, 1.0), row(200, 190.0, 60.0, 0.95)));
		add(cases, "a knee at the lower of two crossings", P95_AND_AVAILABILITY,
				List.of(row(100, 100.0, 50.0, 1.0), row(200, 190.0, 150.0, 0.95)));
		add(cases, "a missed step without its percentiles", P95,
				List.of(row(100, 100.0, 50.0, 1.0), row(200, 0.0, null, 0.0)));
		add(cases, "a missed step without a success rate", AVAILABILITY,
				List.of(row(100, 100.0, 50.0, 1.0), unanswered(200)));
		add(cases, "a missed step without a success rate under an availability of 0", NO_AVAILABILITY,
				List.of(row(100, 100.0, 50.0, 1.0), unanswered(200)));
		add(cases, "a knee below the sweep", P95,
				List.of(at(row(100, 100.0, 120.0, 1.0), API), at(row(200, 200.0, 150.0, 1.0), API)));
		add(cases, "a knee above the sweep", P95, List.of(row(100, 100.0, 50.0, 1.0), row(200, 200.0, 80.0, 1.0)));
		add(cases, "a step that meets above one that missed", P95,
				List.of(row(100, 100.0, 50.0, 1.0), row(200, 200.0, 150.0, 1.0), row(300, 300.0, 90.0, 1.0)));
	}

	// a design with a queue, judged by the messages its requests lost and how old they
	// were when processed (ADR-0137)
	private static void queues(ArrayNode cases) {
		add(cases, "a knee where the availability counting lost messages crosses its objective", AVAILABILITY, List
			.of(queued(row(100, 100.0, 50.0, 1.0), 1.0, 500.0), queued(row(200, 200.0, 60.0, 1.0), 0.95, 500.0)));
		add(cases, "a knee where the message age crosses its objective", MESSAGE_AGE, List
			.of(queued(row(100, 100.0, 50.0, 1.0), 1.0, 500.0), queued(row(200, 200.0, 60.0, 1.0), 1.0, 1500.0)));
		add(cases, "a queue that processed no message", MESSAGE_AGE,
				List.of(queued(row(100, 100.0, 50.0, 1.0), 1.0, 500.0), queued(row(200, 200.0, 60.0, 1.0), 1.0, null)));
		add(cases, "a message age without a queue", MESSAGE_AGE,
				List.of(row(100, 100.0, 50.0, 1.0), row(200, 200.0, 60.0, 1.0)));
	}

	// where the design stops keeping up, and the verdicts around it
	private static void saturations(ArrayNode cases) {
		add(cases, "a saturation at the throughput it plateaus at", P95, List.of(row(500, 500.0, 30.0, 1.0),
				at(row(575, 566.0, 110.0, 1.0), API), at(row(650, 572.0, 900.0, 1.0), API)));
		add(cases, "a latency that jumps", P95_300,
				List.of(row(100, 100.0, 10.0, 1.0), row(200, 200.0, 12.0, 1.0), at(row(300, 300.0, 48.0, 1.0), "DB")));
		add(cases, "past the objectives without saturating", P95_300,
				List.of(row(100, 100.0, 100.0, 1.0), at(row(200, 200.0, 350.0, 1.0), "DB")));
		add(cases, "the default objectives", DEFAULTS, List.of(row(100, 100.0, 20.0, 1.0),
				row(200, 199.0, 60.0, 0.9995), at(row(300, 240.0, 800.0, 0.95), API)));
		add(cases, "two steps at one load", DEFAULTS, List.of(offered(row(400, 388.0, 92.0, 1.0), 389.0),
				at(offered(row(400, 474.0, 230.0, 0.9476), 502.0), API)));
		add(cases, "no completed step", P95, List.of(row(100, null, null, 1.0)));
		add(cases, "a step above the heaviest without a result", P95,
				List.of(row(100, 100.0, 50.0, 1.0), row(200, 200.0, 60.0, 1.0), row(300, null, null, 1.0)));
	}

	// a case, and the engine's reading of it
	private static void add(ArrayNode cases, String name, Objectives objectives, List<SweepRow> rows) {
		SweepAnalysis analysis = SweepAnalysis.of(rows, objectives);
		ObjectNode written = cases.addObject().put("name", name);
		written.set("objectives", RecordCodec.write(objectives));
		ArrayNode steps = written.putArray("rows");
		rows.forEach((row) -> write(steps.addObject(), row));
		ObjectNode expected = written.putObject("expected");
		expected.set("knee", written(analysis.knee()));
		expected.set("saturation", written(analysis.saturation()));
		SweepRow best = analysis.maxWithinSlo();
		expected.put("maxWithinSlo", (best != null) ? best.rps() : null);
		expected.put("saturatedAt", analysis.saturatedAt());
		expected.put("verdict", analysis.verdict());
	}

	// a step's figures the web app's analysis reads, a design with a queue's included
	private static void write(ObjectNode step, SweepRow row) {
		step.put("rps", row.rps())
			.put("offered", row.offered())
			.put("throughput", row.throughput())
			.put("p95", row.p95())
			.put("p99", row.p99())
			.put("successRate", row.successRate())
			.put("bottleneck", row.bottleneck());
		Long lostMessages = row.lostMessages();
		if (lostMessages != null) {
			step.put("lostMessages", lostMessages)
				.put("availability", row.availability())
				.put("messageAgeP95", row.messageAgeP95());
		}
	}

	private static JsonNode written(@Nullable Record value) {
		return (value != null) ? RecordCodec.write(value) : NODES.nullNode();
	}

	// a completed step offered its load, its p99 its p95, no part its bottleneck
	private static SweepRow row(double rps, @Nullable Double throughput, @Nullable Double p95, double successRate) {
		return new SweepRow(rps, rps, throughput, null, p95, p95, p95, successRate, null, null, null, null, "case");
	}

	// a completed step at a load that answered no request, so it has no success rate
	private static SweepRow unanswered(double rps) {
		return new SweepRow(rps, 0.0, 0.0, null, null, null, null, null, null, null, null, null, "case");
	}

	// a step with another p99
	private static SweepRow p99(SweepRow row, double p99) {
		return new SweepRow(row.rps(), row.offered(), row.throughput(), null, row.p95(), p99, row.p95WithFailures(),
				row.successRate(), row.lostMessages(), row.availability(), row.messageAgeP95(), row.bottleneck(),
				row.resultDigest());
	}

	// a step offered another load than its own
	private static SweepRow offered(SweepRow row, double offered) {
		return new SweepRow(row.rps(), offered, row.throughput(), null, row.p95(), row.p99(), row.p95WithFailures(),
				row.successRate(), row.lostMessages(), row.availability(), row.messageAgeP95(), row.bottleneck(),
				row.resultDigest());
	}

	// a step of a design with a queue, the share of its requests that lost no message its
	// availability
	private static SweepRow queued(SweepRow row, double availability, @Nullable Double messageAgeP95) {
		long lost = StrictMath.round(row.rps() * (1 - availability));
		return new SweepRow(row.rps(), row.offered(), row.throughput(), null, row.p95(), row.p99(),
				row.p95WithFailures(), row.successRate(), lost, availability, messageAgeP95, row.bottleneck(),
				row.resultDigest());
	}

	// a step whose run found a part the bottleneck
	private static SweepRow at(SweepRow row, String part) {
		return new SweepRow(row.rps(), row.offered(), row.throughput(), null, row.p95(), row.p99(),
				row.p95WithFailures(), row.successRate(), row.lostMessages(), row.availability(), row.messageAgeP95(),
				part, row.resultDigest());
	}

}
