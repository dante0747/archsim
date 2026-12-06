import { describe, expect, it } from "vitest";
import { verdictOf } from "@/components/editor/workflow";
import { FAMILIES, familyOf, kindOf, shortName, technologyLabel } from "./theme";
import type { Finding, Report } from "./types";

// a run with these findings, 1,000 requests every one of which succeeded within 50 ms, unless the summary says otherwise
const report = (findings: Partial<Finding>[], summary: Partial<Report["summary"]> = {}) =>
  ({ findings, summary: { latencyMs: { p95: 50, p99: 80 }, successRate: 1, throughputRps: 100, arrived: 1000, ...summary } }) as unknown as Report;

const OBJECTIVES = { latencyP95Ms: 300, availability: 0.999 };

describe("theme helpers", () => {
  it("maps component types and categories to kinds", () => {
    expect(kindOf("traffic_source")).toBe("traffic");
    expect(kindOf("load_balancer")).toBe("network");
    expect(kindOf("cache")).toBe("cache");
    expect(kindOf("message_queue")).toBe("messaging");
    expect(kindOf("external_api")).toBe("external");
    expect(kindOf("graph_db", "storage")).toBe("database");
    expect(kindOf("mystery")).toBe("other");
  });

  it("groups every kind into exactly one library family", () => {
    const kinds = ["traffic", "network", "compute", "cache", "database", "messaging", "external", "other"] as const;
    for (const k of kinds) expect(FAMILIES.filter((f) => f.kinds.includes(k))).toHaveLength(1);
    expect(familyOf("database").label).toBe("Data");
  });

  it("names technologies", () => {
    expect(technologyLabel(undefined, "postgresql")).toBe("PostgreSQL");
    expect(technologyLabel({ presets: [{ id: "x", name: "Neo4j graph", technology: "neo4j", family: "Graph", description: "", config: {}, tags: [] }] }, "neo4j")).toBe("Neo4j graph");
    expect(technologyLabel(undefined, "my_custom-db")).toBe("My Custom Db");
    expect(technologyLabel(undefined, undefined)).toBeNull();
  });

  it("derives short rail names", () => {
    expect(shortName("load_balancer", "Load Balancer")).toBe("Balancer");
    expect(shortName("api_gateway", "API Gateway (Kong)")).toBe("API");
  });
});

describe("verdict", () => {
  it("prefers the primary bottleneck, then hot components, else healthy", () => {
    expect(verdictOf(report([{ kind: "cache", title: "x" }, { kind: "bottleneck", title: "API is the primary bottleneck" }]), OBJECTIVES)).toEqual({
      title: "API is the primary bottleneck",
      tone: "bad",
      word: "Bottleneck",
    });
    expect(verdictOf(report([{ kind: "hot", title: "DB is running hot" }]), OBJECTIVES).tone).toBe("warn");
    expect(verdictOf(report([{ kind: "healthy", title: "ok" }]), OBJECTIVES).tone).toBe("ok");
  });

  it("is not healthy when the run misses its objectives, and says which", () => {
    const v = verdictOf(report([{ kind: "healthy", title: "ok" }], { latencyMs: { p95: 450, p99: 600 } } as Partial<Report["summary"]>), OBJECTIVES);
    expect(v).toEqual({ title: "Misses 1 of 2 objectives: Latency p95 450 ms (target ≤ 300 ms)", tone: "bad", word: "Misses objectives" });
  });

  it("is not healthy when more requests failed than allowed, objectives or not", () => {
    const v = verdictOf(report([{ kind: "healthy", title: "ok" }], { successRate: 0.7 }), {});
    expect(v).toEqual({ title: "30.0% of requests failed", tone: "bad", word: "Failing" });
  });

  it("warns when requests had not finished when the run ended", () => {
    const v = verdictOf(report([{ kind: "unfinished", title: "12 requests had not finished when the run ended" }]), OBJECTIVES);
    expect(v).toEqual({ title: "12 requests had not finished when the run ended", tone: "warn", word: "Unfinished" });
  });

  it("is healthy only when it meets its objectives too", () => {
    expect(verdictOf(report([{ kind: "healthy", title: "ok" }]), OBJECTIVES)).toEqual({
      title: "Healthy: meets its objectives and no component is saturated",
      tone: "ok",
      word: "Healthy",
    });
  });
});
