import { describe, expect, it } from "vitest";
import starter from "@/test/fixtures/starter.json";
import { changedSince } from "./design-change";
import type { ArchitectureDocument } from "./types";

const doc = starter as unknown as ArchitectureDocument;

// the design with one change made to a copy of it
const edited = (change: (copy: ArchitectureDocument) => void): ArchitectureDocument => {
  const copy = structuredClone(doc);
  change(copy);
  return copy;
};

describe("whether the design changed since a run", () => {
  it("is unchanged for the same design", () => {
    expect(changedSince(doc, structuredClone(doc))).toBe(false);
  });

  it("ignores what no result depends on: names, descriptions and the order of keys", () => {
    const renamed = edited((d) => {
      d.metadata = { ...d.metadata, name: "Renamed" };
      d.architecture.nodes[0].label = "Renamed part";
      d.architecture.nodes[0].config = Object.fromEntries(Object.entries(d.architecture.nodes[0].config).reverse());
    });
    expect(changedSince(doc, renamed)).toBe(false);
  });

  it("sees a part's setting, a link, the workload, a scenario or an objective change", () => {
    expect(changedSince(doc, edited((d) => (d.architecture.nodes[0].config = { ...d.architecture.nodes[0].config, replicas: 99 })))).toBe(true);
    expect(changedSince(doc, edited((d) => d.architecture.edges.pop()))).toBe(true);
    expect(changedSince(doc, edited((d) => (d.workload = { ...d.workload, rps: d.workload.rps + 1 })))).toBe(true);
    expect(changedSince(doc, edited((d) => (d.scenarios = [])))).toBe(doc.scenarios.length > 0);
    expect(changedSince(doc, edited((d) => (d.objectives = { ...d.objectives, latencyP95Ms: 1 })))).toBe(true);
  });
});
