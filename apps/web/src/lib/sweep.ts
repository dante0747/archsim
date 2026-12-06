/**
 * Breaking-point finder: step the offered load across short runs and read the curve (ADR-0119).
 *
 * The knee is the highest load that still meets every objective, interpolated between the last
 * step that meets them and the first that does not, at the lowest crossing of the objectives that
 * step misses: the same figure the engine, the CI check and /accuracy report. The saturation is
 * where the system stops keeping up (successful throughput below 95% of the offered load) or tail
 * latency jumps (p95 at least 4x the lightest step's and 2x the previous step's, so gradual
 * growth does not count), reported at the throughput it plateaus at. The engine writes the cases
 * this is held to (src/test/fixtures/sweep-cases.json).
 */
import { fmtRps } from "./format";
import { type SloCheck, checksOf, tooManyFailures } from "./slo";
import type { ArchitectureDocument, Objectives, Override, Report, Scenario } from "./types";

export const SWEEP_SCENARIO_PREFIX = "sweep-";
/** The server accepts at most 10 scenarios per batch. */
export const MAX_SWEEP_STEPS = 10;

export interface SweepConfig {
  fromRps: number;
  toRps: number;
  steps: number;
  /** Arrival window per step (s). */
  durationS: number;
  /** Excluded from each step's statistics (s). */
  warmupS: number;
}

export interface SweepRow {
  /** Target offered load of the step (req/s). */
  rps: number;
  runId: string | null;
  offered: number | null;
  throughput: number | null;
  p50: number | null;
  p95: number | null;
  p99: number | null;
  /** p95 counting each failed request as a full client timeout (null in reports before 1.12). */
  p95WithFailures: number | null;
  successRate: number | null;
  errorRate: number | null;
  /** A design with a queue's lost messages (ADR-0084); absent without a queue. */
  lostMessages?: number | null;
  /** The share of requests that succeeded and lost no message; absent without a queue. */
  availability?: number | null;
  /** p95 age of a message when processed, at the slowest queue (ms); null when a queue processed none. */
  messageAgeP95?: number | null;
  /** Label of the primary bottleneck reported for the step, if any. */
  bottleneck: string | null;
}

/** The highest load that meets every objective, and how it was found. */
export interface Knee {
  /** Interpolated between `met` and `missed`; null below or above the sweep. */
  rps: number | null;
  /** Interpolated, below the sweep (its lightest step misses) or above it (every step meets). */
  bound: "interpolated" | "below" | "above";
  /** The last step that meets the objectives, with every lighter one; null below the sweep. */
  met: number | null;
  /** The first step that misses them; null above the sweep. */
  missed: number | null;
}

/** Where the system stops keeping up, and the throughput it reaches there. */
export interface Saturation {
  /** The highest successful throughput the sweep reached up to that step: its plateau. */
  rps: number;
  /** The first step that does not keep up or whose latency jumps. */
  step: number;
  reason: "throughput" | "latency";
}

export interface SweepAnalysis {
  rows: SweepRow[];
  /** The highest load that meets every objective; null when no step completed. */
  knee: Knee | null;
  /** Where the system stops keeping up; null if it never does in range. */
  saturation: Saturation | null;
  /** Heaviest step that meets every objective (contiguously from the lightest step). */
  maxWithinSlo: SweepRow | null;
  /** Bottleneck at the saturation's step (or at the heaviest step when there is none). */
  saturatedAt: string | null;
  /**
   * First step at which more requests failed than the objectives allow. From there on the
   * latency percentiles (successful requests only) no longer describe the load.
   */
  failingFrom: SweepRow | null;
  verdict: string;
}

function niceStep(raw: number): number {
  if (raw <= 0) return 1;
  const mag = 10 ** Math.floor(Math.log10(raw));
  const r = raw / mag;
  const nice = r <= 1 ? 1 : r <= 2 ? 2 : r <= 2.5 ? 2.5 : r <= 5 ? 5 : 10;
  return nice * mag;
}

/** A sensible default range around the current baseline load. */
export function suggestRange(currentRps: number): { fromRps: number; toRps: number } {
  const base = currentRps > 0 ? currentRps : 100;
  const step = niceStep(base / 4);
  const fromRps = Math.max(step, Math.round((base * 0.5) / step) * step);
  const toRps = Math.max(fromRps + step, Math.round((base * 3) / step) * step);
  return { fromRps, toRps };
}

/** Evenly spaced, rounded load levels from `fromRps` to `toRps` (inclusive), unique and ascending. */
export function sweepLevels(cfg: Pick<SweepConfig, "fromRps" | "toRps" | "steps">): number[] {
  const steps = Math.max(2, Math.min(MAX_SWEEP_STEPS, Math.round(cfg.steps)));
  const lo = Math.max(0.1, Math.min(cfg.fromRps, cfg.toRps));
  const hi = Math.max(cfg.fromRps, cfg.toRps);
  const out: number[] = [];
  for (let i = 0; i < steps; i++) {
    const v = lo + ((hi - lo) * i) / (steps - 1);
    const rounded = v >= 100 ? Math.round(v / 5) * 5 : v >= 10 ? Math.round(v) : Math.round(v * 10) / 10;
    if (!out.includes(rounded)) out.push(rounded);
  }
  return out;
}

function safeIdPart(v: number): string {
  return String(v).replace(/[^0-9]/g, "_");
}

/**
 * A copy of `doc` with one generated scenario per load level. Each step runs a constant load at
 * the level for a short window and drops any faults, so the curve measures steady-state capacity.
 * The scenarios exist only in this transient document; the saved design is not changed.
 */
export function buildSweepDocument(
  doc: ArchitectureDocument,
  cfg: SweepConfig,
): { document: ArchitectureDocument; scenarioIds: string[]; levels: number[] } {
  const levels = sweepLevels(cfg);
  const durationS = Math.max(2, cfg.durationS);
  const warmupS = Math.max(0, Math.min(cfg.warmupS, durationS - 1));
  const taken = new Set(doc.scenarios.map((s) => s.id));
  const stamp = Date.now().toString(36).slice(-5);
  const generated: Scenario[] = levels.map((rps, i) => {
    let id = `${SWEEP_SCENARIO_PREFIX}${stamp}-${i + 1}-${safeIdPart(rps)}`.slice(0, 64);
    while (taken.has(id)) id = `${id.slice(0, 60)}-${Math.floor(Math.random() * 1000)}`;
    taken.add(id);
    const w = (path: string, value: unknown): Override => ({ target: { kind: "workload" }, path, value });
    return {
      id,
      name: `Breaking point · ${rps.toLocaleString("en-US")} req/s`,
      description: "Generated by the breaking-point finder (constant load, short run, no faults).",
      overrides: [w("pattern", { kind: "constant" }), w("rps", rps), w("durationS", durationS), w("warmupS", warmupS), w("faults", [])],
    };
  });
  // The document may hold at most 50 scenarios; generated ones take priority in this copy.
  const keep = doc.scenarios.filter((s) => !s.id.startsWith(SWEEP_SCENARIO_PREFIX)).slice(0, 50 - generated.length);
  return {
    document: { ...doc, scenarios: [...keep, ...generated] },
    scenarioIds: generated.map((s) => s.id),
    levels,
  };
}

/** Requests per second that failed at a step (null while unknown). */
export function failedRps(row: Pick<SweepRow, "offered" | "successRate">): number | null {
  return row.offered != null && row.successRate != null ? row.offered * (1 - row.successRate) : null;
}

/** One curve row from a step's report. */
export function sweepRow(rps: number, report: Report | null, runId: string | null = null): SweepRow {
  if (!report) {
    return { rps, runId, offered: null, throughput: null, p50: null, p95: null, p99: null, p95WithFailures: null, successRate: null, errorRate: null, bottleneck: null };
  }
  const s = report.summary;
  const bottleneck = report.findings.find((f) => f.kind === "bottleneck");
  const label = bottleneck?.nodeId ? (report.nodes.find((n) => n.id === bottleneck.nodeId)?.label ?? null) : null;
  const errorRate = s.successRate != null ? 1 - s.successRate : null;
  return {
    rps,
    runId,
    offered: s.offeredRps,
    throughput: s.throughputRps,
    p50: s.latencyMs.p50,
    p95: s.latencyMs.p95,
    p99: s.latencyMs.p99,
    p95WithFailures: s.latencyWithFailuresMs?.p95 ?? null,
    successRate: s.successRate,
    errorRate,
    ...(s.lostMessages != null && { lostMessages: s.lostMessages, availability: s.availability ?? null, messageAgeP95: s.messageAgeP95Ms ?? null }),
    bottleneck: label,
  };
}

// the checks a step is judged by: a run's verdict's, but its throughput, as the step's load is set (ADR-0137)
const stepChecks = (row: SweepRow, obj: Objectives): SloCheck[] => checksOf(obj, row).filter((c) => c.key !== "throughput");

/** Does a step meet the objectives a run's verdict judges, but its throughput? A figure the step lacks misses its objective. */
export function rowMeetsSlo(row: SweepRow, obj: Objectives): boolean | null {
  if (row.throughput == null) return null;
  return stepChecks(row, obj).every((c) => c.pass === true);
}

const fmt = (v: number) => Math.round(v).toLocaleString("en-US");

// from + (to - from) * part / whole, multiplied before it is divided, as the engine's knee is
const between = (met: SweepRow, missed: SweepRow, part: number, whole: number) => met.rps + ((missed.rps - met.rps) * part) / whole;

// where a figure that rose past its target crosses it; the step that met it where the other's figure is unknown or no higher
function rising(met: SweepRow, missed: SweepRow, from: number | null, to: number | null, target: number): number {
  return from == null || to == null || to <= from ? met.rps : between(met, missed, target - from, to - from);
}

// where a figure that fell below its target crosses it; the step that met it where the other's figure is no lower
function falling(met: SweepRow, missed: SweepRow, from: number | null, to: number, target: number): number {
  return from == null || from <= to ? met.rps : between(met, missed, from - target, from - to);
}

// the share a step that lacks one is read as: no request served
const NONE_SERVED = 0;

// whether the missed step misses an objective, as its crossing reads it: a latency or an age it lacks always does
const misses = (c: SloCheck): boolean => (c.actual != null ? c.pass === false : c.better === "lower" || NONE_SERVED < c.target);

// the lowest load at which an objective the missed step misses is crossed, from the figure the step that met it had
function lowestCrossing(met: SweepRow, missed: SweepRow, obj: Objectives): number {
  const before = stepChecks(met, obj);
  const crossings = stepChecks(missed, obj)
    .filter(misses)
    .map((c) => {
      const from = before.find((b) => b.key === c.key)?.actual ?? null;
      return c.better === "lower" ? rising(met, missed, from, c.actual, c.target) : falling(met, missed, from, c.actual ?? NONE_SERVED, c.target);
    });
  return crossings.length > 0 ? Math.min(...crossings) : met.rps;
}

/** The highest load that meets every objective, interpolated between steps (ADR-0119); the rows completed, from the lightest. */
function kneeOf(rows: SweepRow[], obj: Objectives): Knee {
  let last: SweepRow | null = null;
  for (const r of rows) {
    if (rowMeetsSlo(r, obj) === true) {
      last = r;
      continue;
    }
    if (!last) return { rps: null, bound: "below", met: null, missed: r.rps };
    return { rps: lowestCrossing(last, r, obj), bound: "interpolated", met: last.rps, missed: r.rps };
  }
  return { rps: null, bound: "above", met: last ? last.rps : null, missed: null };
}

/** A knee in a few words: about its load, or the step it lies above or below; a dash without one. */
export function kneeLabel(knee: Knee | null): string {
  if (!knee) return fmtRps(null);
  switch (knee.bound) {
    case "interpolated":
      return knee.rps != null ? `≈ ${fmtRps(knee.rps)}` : fmtRps(null);
    case "above":
      return knee.met != null ? `above ${fmtRps(knee.met)}` : fmtRps(null);
    case "below":
      return knee.missed != null ? `below ${fmtRps(knee.missed)}` : fmtRps(null);
  }
}

/** The first step that does not keep up or whose latency jumps (another may share its load), at the throughput reached up to it. */
function saturationOf(rows: SweepRow[]): { row: SweepRow; saturation: Saturation } | null {
  const lightest = rows.find((r) => r.p95 != null)?.p95 ?? null;
  let plateau = 0;
  for (let i = 0; i < rows.length; i++) {
    const r = rows[i];
    plateau = Math.max(plateau, r.throughput ?? 0);
    const offered = r.offered != null && r.offered !== 0 ? r.offered : r.rps;
    if (offered > 0 && (r.throughput ?? 0) < 0.95 * offered) return { row: r, saturation: { rps: plateau, step: r.rps, reason: "throughput" } };
    const prev = i > 0 ? rows[i - 1].p95 : null;
    if (lightest != null && prev != null && r.p95 != null && r.p95 >= 4 * lightest && r.p95 >= 2 * prev && r.p95 - lightest >= 5) {
      return { row: r, saturation: { rps: plateau, step: r.rps, reason: "latency" } };
    }
  }
  return null;
}

export function analyzeSweep(input: SweepRow[], obj: Objectives): SweepAnalysis {
  const rows = input.filter((r) => r.throughput != null).sort((a, b) => a.rps - b.rps);
  if (rows.length === 0) {
    return { rows, knee: null, saturation: null, maxWithinSlo: null, saturatedAt: null, failingFrom: null, verdict: "No completed steps yet." };
  }
  const knee = kneeOf(rows, obj);
  const saturated = saturationOf(rows);
  const saturation = saturated?.saturation ?? null;
  let maxWithinSlo: SweepRow | null = null;
  for (const r of rows) {
    if (rowMeetsSlo(r, obj) === true) maxWithinSlo = r;
    else break;
  }
  const first = rows[0];
  const last = rows[rows.length - 1];
  const saturatedAt = (saturated?.row ?? last).bottleneck;
  let verdict: string;
  if (knee.bound === "below") {
    verdict = `Misses the objectives already at ${fmt(first.rps)} req/s, the lightest step.`;
  } else if (knee.bound === "above" && !saturation) {
    // with no result above the heaviest step that completed (it failed or is still running), nothing says how the
    // design would have fared there, so the verdict claims no headroom
    const without = input.filter((r) => r.throughput == null && r.rps > last.rps).length;
    verdict =
      without === 1
        ? `Holds ${fmt(last.rps)} req/s within the objectives; the step above it has no result.`
        : without > 1
          ? `Holds ${fmt(last.rps)} req/s within the objectives; the ${without} steps above it have no result.`
          : `Holds ${fmt(last.rps)} req/s within the objectives with no sign of saturation. Try a higher range to find the limit.`;
  } else {
    verdict = `Holds ${knee.rps != null ? `about ${fmt(knee.rps)}` : fmt(last.rps)} req/s within the objectives`;
    if (saturation) {
      verdict += `; ${saturation.reason === "latency" ? "latency climbs sharply" : "saturates"} at about ${fmt(saturation.rps)} req/s`;
      if (saturatedAt) verdict += ` at ${saturatedAt}`;
    }
    verdict += ".";
  }
  const failingFrom = rows.find((r) => tooManyFailures(r.successRate, obj)) ?? null;
  return { rows, knee, saturation, maxWithinSlo, saturatedAt, failingFrom, verdict };
}
