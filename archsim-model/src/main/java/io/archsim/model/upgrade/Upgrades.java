package io.archsim.model.upgrade;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.document.ArchitectureDocument;
import io.archsim.model.text.PythonText;

/**
 * The upgrade chain from schema 1.0 to the current one (ADR-0023): one {@link Upgrade}
 * per version, applied in turn, as the Python engine's {@code migrate_document} does.
 * Every step up to 1.8 only adds optional fields, so older documents read unchanged; the
 * step to 1.9 leaves a third-party API's price of 0 unset ({@link UnsetApiPrices}), the
 * step to 1.11 pins a design's vCPUs to whole cores ({@link PinWholeCores}), and the step
 * to 1.12 raises a periodic loop's interval above 0 and under a tenth of a second to a
 * tenth ({@link RaiseIntervalFloors}). Each of those three notes the values it changes
 * (ADR-0139).
 *
 * <p>
 * A document newer than the current schema, or with no path to it, is refused with a
 * message saying why, rather than guessed at.
 */
public final class Upgrades {

	/** The chain, oldest first; a schema change adds a step at the end. */
	public static final List<Upgrade> CHAIN = List.of(
			Upgrade.additive("1.0", "1.1",
					"1.1 adds optional provenance and calibration, the empirical distribution and the trace"
							+ " traffic pattern"),
			Upgrade.additive("1.1", "1.2", "1.2 adds optional pricing (generic by default, as before)"),
			Upgrade.additive("1.2", "1.3",
					"1.3 adds the link settings readsOnMiss and continueOnFailure (cache-aside; off by default,"
							+ " as before) and lets a cache leave its misses to its callers"),
			Upgrade.additive("1.3", "1.4",
					"1.4 adds the optional part setting instanceType (the instance type a part runs on, kept"
							+ " while it covers the part's CPU and memory; empty: the cheapest that does, as before)"),
			Upgrade.additive("1.4", "1.5",
					"1.5 adds the service settings cpuShare (the share of service time that needs a CPU core;"
							+ " 1 by default, as before) and memoryPerRpsMb (memory that grows with throughput;"
							+ " 0 by default, as before)"),
			Upgrade.additive("1.5", "1.6",
					"1.6 adds the service setting serviceTimeByLoad (empty by default: the same service time"
							+ " at every load, as before) and the message-queue settings consumerConcurrency and"
							+ " fetchOverheadMs (empty by default: each message taken as soon as a consumer is"
							+ " free, as before)"),
			Upgrade.additive("1.6", "1.7",
					"1.7 adds architecture.host (empty by default: each part's vCPUs are its own, as before)"
							+ " and the service, database and cache setting siblingSpeed (empty by default: every"
							+ " vCPU a full core, as before)"),
			Upgrade.additive("1.7", "1.8",
					"1.8 adds workload.peakHoursPerMonth (0 by default: the month is billed at the base load,"
							+ " as before)"),
			new Upgrade("1.8", "1.9",
					"1.9 lets a third-party API's costPerMillionRequests be left unset (its technology preset's"
							+ " price, else not priced); a saved design wrote the old default of 0, so a 0 is left"
							+ " unset",
					new UnsetApiPrices()),
			Upgrade.additive("1.9", "1.10",
					"1.10 adds objectives.messageAgeP95Ms (empty by default: no objective judges how old a"
							+ " message is when processed, as before)"),
			new Upgrade("1.10", "1.11",
					"1.11 counts the vCPUs of a service, database or cache with 2 or more vCPU as hyperthread"
							+ " pairs at a sibling speed of 0.6 unless the part, the design's new"
							+ " architecture.siblingSpeed, its instance family, a serverless platform or a"
							+ " Kubernetes pod says they are whole cores; a saved design is pinned to whole cores,"
							+ " as before, with architecture.siblingSpeed: 1 (clear it to put the design on the"
							+ " default)",
					new PinWholeCores()),
			new Upgrade("1.11", "1.12",
					"1.12 runs a periodic loop at most ten times a second: a service's autoscaler evaluation"
							+ " interval, a Kubernetes cluster's autoscaler scan interval and a cache's snapshot"
							+ " interval are at least 0.1 s; a saved design's shorter interval, or its scenario's, is"
							+ " raised to 0.1 s",
					new RaiseIntervalFloors()));

	private static final String CURRENT = ArchitectureDocument.SCHEMA_VERSION;

	private Upgrades() {
	}

	/**
	 * The document upgraded to the current schema.
	 * @param raw the document's JSON, as read; it is not changed
	 * @return a copy of the document at the current schema, the steps it took and the
	 * values they changed
	 * @throws UpgradeException when it cannot be
	 */
	public static Upgraded toCurrent(JsonNode raw) {
		return upgrade(raw, CURRENT, CHAIN);
	}

	/**
	 * What upgrading a document to the current schema changes, for whoever reads it to
	 * say so (ADR-0139).
	 * @param raw the document's JSON, as read; it is not changed
	 * @return each value the upgrade changes, in order; none for a document that cannot
	 * be upgraded, which whatever reads it refuses in its own words
	 */
	public static List<UpgradeChange> changesOf(JsonNode raw) {
		try {
			return toCurrent(raw).changes();
		}
		catch (UpgradeException ex) {
			return List.of();
		}
	}

	/**
	 * The document upgraded to {@code target} along {@code chain}.
	 * @param raw the document's JSON, as read; it is not changed
	 * @param target the schema version to upgrade to
	 * @param chain the upgrade steps, oldest first
	 * @return a copy of the document at {@code target}, the steps it took and the values
	 * they changed
	 * @throws UpgradeException when it cannot be
	 */
	public static Upgraded upgrade(JsonNode raw, String target, List<Upgrade> chain) {
		if (!(raw instanceof ObjectNode object)) {
			throw new UpgradeException("an architecture document must be a JSON object");
		}
		JsonNode stamped = object.get("schemaVersion");
		if (stamped == null || stamped.isNull()) {
			throw new UpgradeException("missing 'schemaVersion'; is this an ArchSim architecture document?");
		}
		String version = PythonText.str(stamped);
		refuseNewer(version, target);
		Map<String, Upgrade> steps = new LinkedHashMap<>();
		chain.forEach((step) -> steps.put(step.from(), step));
		ObjectNode document = object.deepCopy();
		List<String> notes = new ArrayList<>();
		List<UpgradeChange> changes = new ArrayList<>();
		while (!version.equals(target)) {
			Upgrade step = steps.get(version);
			if (step == null || notes.size() > chain.size()) {
				throw new UpgradeException("no migration path from schema %s to %s".formatted(version, target));
			}
			document = step.apply().apply(document, changes::add);
			document.put("schemaVersion", step.to());
			notes.add("migrated schema %s -> %s".formatted(version, step.to()));
			version = step.to();
		}
		return new Upgraded(document, notes, changes);
	}

	// a document newer than the target is refused rather than guessed at
	private static void refuseNewer(String version, String target) {
		if (SchemaVersion.parse(version).isNewerThan(SchemaVersion.parse(target))) {
			throw new UpgradeException(
					("this document uses schema %s, newer than the supported %s. Upgrade ArchSim" + " to open it.")
						.formatted(version, target));
		}
	}

}
