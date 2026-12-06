import { describe, expect, it } from "vitest";
import starter from "@/test/fixtures/starter.json";
import sweepCases from "@/test/fixtures/sweep-cases.json";
import {
  MAX_SWEEP_STEPS,
  SWEEP_SCENARIO_PREFIX,
  type SweepRow,
  analyzeSweep,
  buildSweepDocument,
  failedRps,
  kneeLabel,
  rowMeetsSlo,
  suggestRange,
  sweepLevels,
  sweepRow,
} from "./sweep";
import { failureAllowance, tooManyFailures } from "./slo";
import type { ArchitectureDocument, Objectives, Report } from "./types";

const doc = starter as unknown as ArchitectureDocument;

const row = (rps: number, throughput: number, p95: number, successRate = 1, bottleneck: string | null = null): SweepRow => ({
  rps,
  runId: null,
  offered: rps,
  throughput,
  p50: p95 / 3,
  p95,
  p99: p95 * 1.5,
  p95WithFailures: successRate < 0.95 ? 2000 : p95,
  successRate,
  errorRate: 1 - successRate,
  bottleneck,
});

describe("sweep levels", () => {
  it("spaces levels evenly, rounds them and caps the step count at the batch limit", () => {
    expect(sweepLevels({ fromRps: 100, toRps: 1000, steps: 4 })).toEqual([100, 400, 700, 1000]);
    expect(sweepLevels({ fromRps: 50, toRps: 2000, steps: 40 })).toHaveLength(MAX_SWEEP_STEPS);
    expect(sweepLevels({ fromRps: 1000, toRps: 100, steps: 2 })).toEqual([100, 1000]);
  });

  it("suggests a range around the current load", () => {
    const r = suggestRange(400);
    expect(r.fromRps).toBeLessThan(400);
    expect(r.toRps).toBeGreaterThanOrEqual(1200);
  });
});

describe("buildSweepDocument", () => {
  it("adds one constant-load, fault-free scenario per level without touching the original", () => {
    const before = JSON.stringify(doc);
    const { document, scenarioIds, levels } = buildSweepDocument(doc, { fromRps: 100, toRps: 900, steps: 5, durationS: 20, warmupS: 5 });
    expect(JSON.stringify(doc)).toBe(before);
    expect(levels).toEqual([100, 300, 500, 700, 900]);
    expect(scenarioIds).toHaveLength(5);
    expect(document.scenarios).toHaveLength(doc.scenarios.length + 5);
    const s = document.scenarios.find((x) => x.id === scenarioIds[2])!;
    expect(s.id.startsWith(SWEEP_SCENARIO_PREFIX)).toBe(true);
    expect(s.id).toMatch(/^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$/);
    const byPath = Object.fromEntries(s.overrides.map((o) => [o.path, o.value]));
    expect(byPath).toEqual({ pattern: { kind: "constant" }, rps: 500, durationS: 20, warmupS: 5, faults: [] });
    expect(s.overrides.every((o) => o.target.kind === "workload")).toBe(true);
  });

  it("keeps warm-up shorter than the run", () => {
    const { document, scenarioIds } = buildSweepDocument(doc, { fromRps: 10, toRps: 20, steps: 2, durationS: 4, warmupS: 10 });
    const s = document.scenarios.find((x) => x.id === scenarioIds[0])!;
    const w = Object.fromEntries(s.overrides.map((o) => [o.path, o.value]));
    expect(w.warmupS as number).toBeLessThan(w.durationS as number);
  });
});

describe("analyzeSweep", () => {
  const obj = { latencyP95Ms: 300, availability: 0.99 };

  it("finds the knee between the last step within the objectives and the first past them, and the throughput it saturates at", () => {
    const rows = [
      row(200, 200, 40),
      row(400, 399, 60),
      row(600, 598, 150),
      row(800, 640, 900, 0.8, "API Servers"),
      row(1000, 650, 1500, 0.65, "API Servers"),
    ];
    const a = analyzeSweep(rows, obj);
    // the success rate crosses 99% a twentieth of the way from 600 to 800, before the p95 crosses 300 ms
    expect(a.knee?.bound).toBe("interpolated");
    expect(a.knee?.rps).toBeCloseTo(610, 9);
    expect(a.saturation).toEqual({ rps: 640, step: 800, reason: "throughput" });
    expect(a.maxWithinSlo?.rps).toBe(600);
    expect(a.saturatedAt).toBe("API Servers");
    expect(a.verdict).toBe("Holds about 610 req/s within the objectives; saturates at about 640 req/s at API Servers.");
  });

  it("finds a latency saturation even when throughput still keeps up", () => {
    const a = analyzeSweep([row(100, 100, 20), row(200, 200, 25), row(300, 299, 90)], { latencyP95Ms: 500 });
    expect(a.knee?.bound).toBe("above");
    expect(a.saturation).toEqual({ rps: 299, step: 300, reason: "latency" });
  });

  it("says when no saturation was found, or when even the lightest step fails", () => {
    expect(analyzeSweep([row(100, 100, 20), row(200, 200, 22)], obj).verdict).toMatch(/no sign of saturation/);
    expect(analyzeSweep([row(100, 100, 400), row(200, 200, 450)], obj).verdict).toMatch(/already at 100 req\/s/);
    expect(analyzeSweep([], obj).verdict).toBe("No completed steps yet.");
  });

  it("ignores steps that did not complete", () => {
    const a = analyzeSweep([row(100, 100, 20), sweepRow(200, null)], obj);
    expect(a.rows).toHaveLength(1);
  });

  it("checks each step against latency and availability objectives", () => {
    expect(rowMeetsSlo(row(100, 100, 200), obj)).toBe(true);
    expect(rowMeetsSlo(row(100, 100, 400), obj)).toBe(false);
    expect(rowMeetsSlo(row(100, 100, 200, 0.95), obj)).toBe(false);
    expect(rowMeetsSlo(sweepRow(100, null), obj)).toBeNull();
  });

  // a step of a design with a queue, every request succeeding (ADR-0137)
  const queued = (availability: number, messageAgeP95: number | null): SweepRow => ({
    ...row(100, 100, 50),
    lostMessages: Math.round(100 * (1 - availability)),
    availability,
    messageAgeP95,
  });

  it("checks a step of a design with a queue against its availability, counting the messages lost", () => {
    expect(rowMeetsSlo(queued(0.97, 200), { availability: 0.99 })).toBe(false);
  });

  it("checks a step of a design with a queue against its messages' age", () => {
    expect(rowMeetsSlo(queued(1, 200), { messageAgeP95Ms: 1000 })).toBe(true);
    expect(rowMeetsSlo(queued(1, 2500), { messageAgeP95Ms: 1000 })).toBe(false);
  });

  it("misses the message age at a step whose queue processed no message", () => {
    expect(rowMeetsSlo(queued(1, null), { messageAgeP95Ms: 1000 })).toBe(false);
  });

  it("does not judge a message age without a queue", () => {
    expect(rowMeetsSlo(row(100, 100, 50), { messageAgeP95Ms: 1000 })).toBe(true);
  });
});

describe("sweepRow", () => {
  it("reads KPIs and the bottleneck label from a report", () => {
    const report = {
      summary: { offeredRps: 500, throughputRps: 480, successRate: 0.96, latencyMs: { p50: 10, p95: 50, p99: 90 } },
      findings: [{ kind: "bottleneck", nodeId: "api" }],
      nodes: [{ id: "api", label: "API Servers" }],
    } as unknown as Report;
    const r = sweepRow(500, report, "run-1");
    expect(r).toMatchObject({ rps: 500, runId: "run-1", throughput: 480, p95: 50, p95WithFailures: null, bottleneck: "API Servers" });
    expect(r.errorRate).toBeCloseTo(0.04, 9);
  });

  it("reads the p95 that counts failures when the report has it (1.12+)", () => {
    const report = {
      summary: { offeredRps: 500, throughputRps: 400, successRate: 0.8, latencyMs: { p50: 10, p95: 50, p99: 90 }, latencyWithFailuresMs: { p50: 12, p95: 2000, p99: 2000 } },
      findings: [],
      nodes: [],
    } as unknown as Report;
    expect(sweepRow(500, report).p95WithFailures).toBe(2000);
  });

  it("reads a design with a queue's lost messages, availability and message age", () => {
    const report = {
      summary: { offeredRps: 100, throughputRps: 100, successRate: 1, latencyMs: { p50: 4, p95: 9, p99: 12 }, lostMessages: 30, availability: 0.97, messageAgeP95Ms: 2500 },
      findings: [],
      nodes: [],
    } as unknown as Report;
    expect(sweepRow(100, report)).toMatchObject({ lostMessages: 30, availability: 0.97, messageAgeP95: 2500 });
  });
});

describe("failed requests in the sweep", () => {
  // The starter's curve: p95 stays near the objective while almost half the requests fail.
  const rows = [row(485, 487, 178), row(630, 521, 298, 0.8295, "API Servers"), row(915, 524, 304, 0.5716, "API Servers")];

  it("finds the first step that failed more requests than the availability objective allows", () => {
    expect(analyzeSweep(rows, { latencyP95Ms: 300, availability: 0.999 }).failingFrom?.rps).toBe(630);
    expect(analyzeSweep([row(100, 100, 20, 0.995)], { availability: 0.99 }).failingFrom).toBeNull();
  });

  it("allows 1% of failures when no availability objective is set", () => {
    expect(analyzeSweep([row(100, 100, 20, 0.995), row(200, 190, 30, 0.95)], {}).failingFrom?.rps).toBe(200);
  });

  it("gives the failed rate of a step", () => {
    expect(failedRps(rows[2])).toBeCloseTo(915 * (1 - 0.5716));
    expect(failedRps(sweepRow(200, null))).toBeNull();
  });
});

describe("tooManyFailures", () => {
  it("compares the failed share with the availability objective's allowance", () => {
    expect(tooManyFailures(0.999, { availability: 0.999 })).toBe(false);
    expect(tooManyFailures(0.998, { availability: 0.999 })).toBe(true);
    expect(tooManyFailures(0.99, {})).toBe(false);
    expect(tooManyFailures(0.98, {})).toBe(true);
    expect(tooManyFailures(null, {})).toBe(false);
    expect(failureAllowance({ availability: 0.995 })).toBeCloseTo(0.005);
  });
});

describe("kneeLabel", () => {
  it("names an interpolated knee by its load", () => {
    expect(kneeLabel({ rps: 610.4, bound: "interpolated", met: 600, missed: 700 })).toBe("≈ 610 req/s");
  });

  it("names a knee above the sweep by its heaviest step", () => {
    expect(kneeLabel({ rps: null, bound: "above", met: 900, missed: null })).toBe("above 900 req/s");
  });

  it("names a knee below the sweep by its lightest step", () => {
    expect(kneeLabel({ rps: null, bound: "below", met: null, missed: 100 })).toBe("below 100 req/s");
  });

  it("is a dash without a knee", () => {
    expect(kneeLabel(null)).toBe("–");
  });
});

/** A breaking-point case the engine wrote: a sweep's steps and objectives, and the engine's reading of them. */
interface SweepCase {
  name: string;
  objectives: Objectives;
  rows: {
    rps: number;
    offered: number | null;
    throughput: number | null;
    p95: number | null;
    p99: number | null;
    successRate: number | null;
    /** A design with a queue's figures (ADR-0137); absent without one. */
    lostMessages?: number;
    availability?: number;
    messageAgeP95?: number | null;
    bottleneck: string | null;
  }[];
  expected: {
    knee: { rps: number | null; bound: string; met: number | null; missed: number | null } | null;
    saturation: { rps: number; step: number; reason: string } | null;
    maxWithinSlo: number | null;
    saturatedAt: string | null;
    verdict: string;
  };
}

describe("the engine's breaking-point cases (ADR-0119)", () => {
  for (const c of sweepCases as SweepCase[]) {
    it(c.name, () => {
      const rows = c.rows.map((r) => ({ ...r, runId: null, p50: null, p95WithFailures: r.p95, errorRate: r.successRate == null ? null : 1 - r.successRate }));
      const a = analyzeSweep(rows, c.objectives);
      const { knee } = c.expected;
      expect(a.knee).toEqual(knee && { ...knee, rps: knee.rps == null ? null : expect.closeTo(knee.rps, 9) });
      expect(a.saturation).toEqual(c.expected.saturation);
      expect(a.maxWithinSlo?.rps ?? null).toBe(c.expected.maxWithinSlo);
      expect(a.saturatedAt).toBe(c.expected.saturatedAt);
      expect(a.verdict).toBe(c.expected.verdict);
    });
  }
});
