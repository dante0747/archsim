/**
 * Service-level objectives: evaluate a run against the document's objectives, per run and per
 * time bucket (for budget burn and for marking breaches on the flight-recorder timeline).
 */
import type { Objectives, Report, ReportTimeseries } from "./types";

export type SloKey = "p95" | "p99" | "availability" | "throughput" | "messageAge";

export interface SloCheck {
  key: SloKey;
  label: string;
  /** Target value: ms for latency and a message's age, share (0..1) for availability, req/s for throughput. */
  target: number;
  actual: number | null;
  /** null when the run has no data for this metric */
  pass: boolean | null;
  better: "lower" | "higher";
}

export interface SloResult {
  checks: SloCheck[];
  /** null when no objective is set */
  pass: boolean | null;
  met: number;
  total: number;
}

/** The figures a run, or a sweep's step, is judged by; a design with a queue's last three, absent without one. */
export interface SloFigures {
  p95: number | null;
  p99: number | null;
  successRate: number | null;
  throughput: number | null;
  lostMessages?: number | null;
  availability?: number | null;
  messageAgeP95?: number | null;
}

/** Each objective set, checked against a run's report. */
export function sloChecks(obj: Objectives, report: Pick<Report, "summary">): SloCheck[] {
  const s = report.summary;
  return checksOf(obj, {
    p95: s.latencyMs.p95,
    p99: s.latencyMs.p99,
    successRate: s.successRate,
    throughput: s.throughputRps,
    lostMessages: s.lostMessages,
    availability: s.availability,
    messageAgeP95: s.messageAgeP95Ms,
  });
}

/** Each objective set, checked against the figures: the one rule a run's verdict and a sweep's steps share (ADR-0137). */
export function checksOf(obj: Objectives, f: SloFigures): SloCheck[] {
  const checks: SloCheck[] = [];
  const add = (key: SloKey, label: string, target: number | null | undefined, actual: number | null, better: "lower" | "higher") => {
    if (target == null) return;
    const pass = actual == null ? null : better === "lower" ? actual <= target : actual >= target;
    checks.push({ key, label, target, actual, pass, better });
  };
  add("p95", "Latency p95", obj.latencyP95Ms, f.p95, "lower");
  add("p99", "Latency p99", obj.latencyP99Ms, f.p99, "lower");
  // a design with queues counts a lost message as a failed request (report 1.19+, ADR-0084)
  add("availability", "Availability", obj.availability, f.availability ?? f.successRate, "higher");
  add("throughput", "Throughput", obj.minThroughputRps, f.throughput, "higher");
  // a message's age judges only a run whose design has a queue, which reports its lost messages
  if (f.lostMessages != null) add("messageAge", "Message age p95", obj.messageAgeP95Ms, f.messageAgeP95 ?? null, "lower");
  return checks;
}

/** A missed objective with its figure and target: "Latency p95 450 ms (target ≤ 300 ms)". */
export function missedObjectiveText(c: SloCheck): string {
  return `${c.label} ${formatSloValue(c.key, c.actual)} (target ${c.better === "lower" ? "≤" : "≥"} ${formatSloValue(c.key, c.target)})`;
}

const SYNCHRONOUS: SloKey[] = ["p95", "p99", "availability", "throughput"];

/** The objectives to offer: the message age's too for a design with a queue, or one that sets it (ADR-0084). */
export function objectiveKeys(hasQueue: boolean, obj: Objectives): SloKey[] {
  return hasQueue || obj.messageAgeP95Ms != null ? [...SYNCHRONOUS, "messageAge"] : SYNCHRONOUS;
}

/** Share of failed requests above which latency percentiles stop describing the load: the
 * availability objective's allowance, or 1% without one. */
export function failureAllowance(obj: Objectives): number {
  return obj.availability != null ? Math.max(0, 1 - obj.availability) : 0.01;
}

/**
 * Whether more requests failed than the objectives allow. Latency percentiles cover successful
 * requests only, so a run like this can look fast while much of its traffic failed: charts mark
 * it instead of letting its latency speak for the whole load.
 */
export function tooManyFailures(successRate: number | null | undefined, obj: Objectives): boolean {
  return successRate != null && 1 - successRate > failureAllowance(obj) + 1e-9;
}

export function evaluateSlo(obj: Objectives, report: Pick<Report, "summary">): SloResult {
  const checks = sloChecks(obj, report);
  const decided = checks.filter((c) => c.pass !== null);
  const met = decided.filter((c) => c.pass).length;
  return {
    checks,
    pass: checks.length === 0 ? null : decided.length < checks.length ? (met < decided.length ? false : null) : met === decided.length,
    met,
    total: checks.length,
  };
}

/**
 * Error budget over the measured window: the failures the availability objective allows versus
 * the failures that happened. `consumed` > 1 means the budget is exhausted.
 */
export function errorBudget(obj: Objectives, report: Pick<Report, "summary">): {
  allowed: number;
  failed: number;
  consumed: number | null;
} | null {
  if (obj.availability == null) return null;
  const m = report.summary.accounting.measured;
  const failed = m.failed + m.timedOut;
  const allowed = (1 - obj.availability) * m.arrived;
  return { allowed, failed, consumed: allowed > 0 ? failed / allowed : failed > 0 ? Infinity : 0 };
}

/**
 * Per-bucket compliance: a bucket breaches when its p95 exceeds the latency target or its
 * success share drops below the availability target. null = no traffic in that bucket.
 */
export function sloTimeline(obj: Objectives, ts: ReportTimeseries): (boolean | null)[] {
  return ts.t.map((_, i) => {
    const thr = ts.throughputRps[i];
    const err = (ts.errorRps[i] ?? 0) + (ts.timeoutRps[i] ?? 0);
    const total = (thr ?? 0) + err;
    if (!total) return null;
    if (obj.latencyP95Ms != null && (ts.latencyP95Ms[i] ?? 0) > obj.latencyP95Ms) return false;
    if (obj.latencyP99Ms != null && (ts.latencyP99Ms[i] ?? 0) > obj.latencyP99Ms) return false;
    if (obj.availability != null && (thr ?? 0) / total < obj.availability) return false;
    return true;
  });
}

/** Human formatting of a check's target/actual. */
export function formatSloValue(key: SloKey, v: number | null): string {
  if (v == null) return "–";
  if (key === "availability") return `${(v * 100).toFixed(v >= 0.999 ? 2 : 1)}%`;
  if (key === "throughput") return `${Math.round(v).toLocaleString("en-US")} req/s`;
  if (key === "messageAge" && v >= 1000) return `${(v / 1000).toFixed(1)} s`;
  return `${v < 10 ? v.toFixed(1) : Math.round(v)} ms`;
}
