package io.archsim.engine.sizing.audit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import io.archsim.engine.cost.CostEstimator;
import io.archsim.engine.load.BaseRate;
import io.archsim.model.DesignDocuments;
import io.archsim.model.catalog.ComponentFacts;
import io.archsim.model.catalog.Preset;
import io.archsim.model.component.external.ExternalApiSpec;
import io.archsim.model.component.standard.StandardComponents;

/**
 * Each per-request cost line of a run against a hand calculation: the part's rate while
 * the offered load was at the base (from the run's own series), times the month, times
 * each list price; within 10%. The calls a queue before the part carries are counted for
 * the messages the queue accepts at the base, at what a message cost over the whole run,
 * by the cost's own rule (ADR-0118): for those lines the check follows that rule's
 * arithmetic from the run's series rather than checking the rule, and it does not leave
 * out the buckets in which a fault acted on a queue, since no template sets a fault. It
 * bills the whole month at the base load: no template with a priced per-request line sets
 * peak hours (ADR-0074), and one that does needs its peak hours here too.
 */
final class PerRequestCheck {

	/** A per-request cost line is within this share of the hand calculation. */
	private static final double SLACK = 0.10;

	// a bucket whose offered load is at most this multiple of the base is at the base
	private static final double AT_BASE = 1.25;

	private static final double MILLION = 1e6;

	private static final double MS_PER_SECOND = 1000.0;

	private static final double MIB_PER_GIB = 1024.0;

	private static final String API_PRICE = "costPerMillionRequests";

	/**
	 * The third-party API presets, whose prices stand in for one left unset (ADR-0081).
	 */
	private static final List<Preset> API_PRESETS = new ComponentFacts(StandardComponents.registry())
		.type(ExternalApiSpec.TYPE)
		.orElseThrow()
		.presets();

	private final AuditedRun run;

	private final List<Integer> buckets;

	private final double base;

	private final Map<String, @Nullable Double> rates;

	private final Map<String, Double> atBase = new HashMap<>();

	/**
	 * The check of a run.
	 * @param run the run
	 */
	PerRequestCheck(AuditedRun run) {
		JsonNode input = run.report().path("input");
		JsonNode offeredRps = run.report().path("timeseries").path("offeredRps");
		this.run = run;
		this.base = BaseRate.of(DesignDocuments.load(input).workload());
		List<Integer> window = run.window();
		List<Integer> calm = window.stream()
			.filter((bucket) -> offeredRps.path(bucket).doubleValue() <= this.base * AT_BASE)
			.toList();
		this.buckets = calm.isEmpty() ? window : calm;
		this.rates = TemplateRuns.rates(input.get("pricing"));
	}

	/**
	 * Each per-request line's check; DynamoDB's on-demand units, which depend on the
	 * read/write split, are left to {@code CostEstimatorTests} (its
	 * {@code cost/cases.json} has them).
	 * @return the checks
	 */
	List<AuditCheck> checks() {
		List<AuditCheck> checks = new ArrayList<>();
		for (JsonNode line : this.run.report().path("cost").path("byNode")) {
			JsonNode node = this.run.node(AuditJson.text(line.path("id")));
			if (AuditJson.is(line.path("unit"), "million") && AuditJson.truthy(line.path("monthly"))
					&& !node.isMissingNode()) {
				Hand hand = byHand(node, line);
				if (hand != null) {
					checks.add(check(line, hand));
				}
			}
		}
		return checks;
	}

	private AuditCheck check(JsonNode line, Hand hand) {
		double monthly = line.path("monthly").doubleValue();
		boolean ok = hand.monthly() == 0 || Math.abs(monthly - hand.monthly()) <= SLACK * hand.monthly();
		return new AuditCheck(AuditJson.text(line.path("id")), "per-request", ok,
				String.format(Locale.ROOT, "$%,.2f vs $%,.2f by hand (%s)", monthly, hand.monthly(), hand.how()));
	}

	// a part's rate at the base: as measured there, scaled by its links' calls counted
	// over those measured; the links out of a queue whose consumers keep up with the
	// messages it accepts at the base count the calls a message cost over the whole run,
	// for each of those messages
	private double atBase(String id) {
		Double known = this.atBase.get(id);
		if (known != null) {
			return known;
		}
		double measured = measured(this.run.node(id).path("timeseries").path("arrivalRps"));
		double seen = 0;
		double counted = 0;
		for (JsonNode link : this.run.report().path("edges")) {
			if (AuditJson.text(link.path("target")).equals(id)) {
				double calls = measured(link.path("timeseries").path("callRps"));
				seen += calls;
				counted += carried(link, calls);
			}
		}
		double rate = (seen > 0) ? measured * counted / seen : Math.max(measured, counted);
		this.atBase.put(id, rate);
		return rate;
	}

	// a link's calls at the base, counted as its part's rate there is
	private double carried(JsonNode link, double calls) {
		String id = AuditJson.text(link.path("source"));
		JsonNode source = this.run.node(id);
		double rate = atBase(id);
		JsonNode series = source.path("timeseries");
		double measured = measured(series.path("arrivalRps"));
		if (!AuditJson.is(source.path("type"), "message_queue")) {
			return (measured > 0) ? calls * rate / measured : calls;
		}
		double accepted = measured - measured(series.path("rejectedRps")) - measured(series.path("droppedRps"));
		double messages = (measured > 0) ? accepted * rate / measured : rate;
		double processed = overRun(series.path("completedRps")) - overRun(series.path("droppedRps"))
				- source.path("summary").path("backlogAtEnd").asLong(0);
		boolean keepsUp = source.path("summary").path("capacityRps").asDouble(0.0) >= messages;
		return (processed > 0 && keepsUp) ? link.path("attemptsTotal").asDouble(0.0) / processed * messages : calls;
	}

	// a series' mean in the base's buckets, scaled to the base; zero for a series
	// the part does not have
	private double measured(JsonNode series) {
		if (!series.isArray()) {
			return 0.0;
		}
		JsonNode offered = this.run.report().path("timeseries").path("offeredRps");
		return mean(series, this.buckets) * this.base / mean(offered, this.buckets);
	}

	// a count over the whole run, from its rate in each bucket
	private double overRun(JsonNode series) {
		double bucketS = this.run.report().path("timeseries").path("bucketS").doubleValue();
		double count = 0;
		for (JsonNode rate : series) {
			count += rate.asDouble(0.0) * bucketS;
		}
		return count;
	}

	// an API's list price a million calls: the design's, else its technology preset's
	// (ADR-0081), else none
	private static double apiPrice(JsonNode config) {
		JsonNode set = config.path(API_PRICE);
		if (set.isNumber()) {
			return set.doubleValue();
		}
		String technology = AuditJson.text(config.path("technology"));
		return API_PRESETS.stream()
			.filter((preset) -> preset.technology().equals(technology))
			.flatMap((preset) -> preset.setting(API_PRICE).stream())
			.findFirst()
			.map(JsonNode::doubleValue)
			.orElse(0.0);
	}

	// the line by hand; null for a DynamoDB table. The order decides a part that
	// is several of these: its type first, then an API gateway's or SQS's
	// technology, then a serverless platform, then DynamoDB's technology
	private @Nullable Hand byHand(JsonNode node, JsonNode line) {
		JsonNode config = this.run.config(AuditJson.text(line.path("id")));
		double rps = atBase(AuditJson.text(node.path("id")));
		double month = rps * CostEstimator.SECONDS_PER_MONTH;
		String technology = AuditJson.text(config.path("technology"));
		String perSecond = String.format(Locale.ROOT, "%.1f req/s", rps);
		if (AuditJson.is(node.path("type"), "external_api")) {
			return new Hand(month * apiPrice(config) / MILLION, String.format(Locale.ROOT, "%.1f calls/s", rps));
		}
		if ("api_gateway".equals(technology)) {
			return new Hand(month * rate("apiGatewayPerMillion") / MILLION, perSecond);
		}
		if ("sqs".equals(technology)) {
			return new Hand(month * 3 * rate("queuePerMillionRequests") / MILLION,
					String.format(Locale.ROOT, "%.1f messages/s x 3 requests", rps));
		}
		if (AuditJson.is(config.path("platform"), "serverless")) {
			return serverlessByHand(node, config, rps, month);
		}
		if ("dynamodb".equals(technology)) {
			return null;
		}
		return new Hand(month * AuditJson.number(line.path("unitPrice"), 0.0) / MILLION, perSecond);
	}

	// a function: its invocations and its duration times its memory
	private Hand serverlessByHand(JsonNode node, JsonNode config, double rps, double month) {
		double came = sum(node.path("timeseries").path("arrivalRps"));
		double duration = (came != 0) ? sum(node.path("timeseries").path("inflightMean")) / came : 0.0;
		double gib = AuditJson.number(config.path("memoryGib"), 0.0);
		return new Hand(
				month * (rate("serverlessPerMillionRequests") / MILLION + duration * gib * rate("serverlessGbSecond")),
				String.format(Locale.ROOT, "%.1f invocations/s x %.1f ms x %,.0f MB", rps, duration * MS_PER_SECOND,
						gib * MIB_PER_GIB));
	}

	private double rate(String name) {
		return Objects.requireNonNullElse(this.rates.get(name), 0.0);
	}

	private double sum(JsonNode series) {
		return this.buckets.stream().mapToDouble((bucket) -> series.path(bucket).doubleValue()).sum();
	}

	private static double mean(JsonNode series, List<Integer> buckets) {
		return buckets.stream().mapToDouble((bucket) -> series.path(bucket).doubleValue()).sum() / buckets.size();
	}

	/**
	 * A cost line by hand.
	 *
	 * @param monthly its monthly cost
	 * @param how the rate it was worked out from
	 */
	private record Hand(double monthly, String how) {
	}

}
