/**
 * Whether the design changed since a run, in anything its result depends on: its parts' types and settings, its links,
 * the architecture's own settings, the workload, the scenarios and the objectives. Names, descriptions and the order of
 * keys are not compared, and a missing field reads as an empty one.
 */
import type { ArchitectureDocument } from "./types";

// what a run's result depends on
function simulated(doc: ArchitectureDocument): unknown {
  const { nodes, edges, ...architecture } = doc.architecture;
  return {
    nodes: nodes.map((n) => ({ id: n.id, type: n.type, config: n.config })),
    edges: edges.map((e) => ({ ...e, label: undefined })),
    architecture,
    workload: doc.workload,
    scenarios: doc.scenarios,
    objectives: doc.objectives,
  };
}

// a value with its keys sorted and its empty fields dropped, so two that mean the same are written the same
function canonical(value: unknown): unknown {
  if (Array.isArray(value)) return value.map(canonical);
  if (value === null || typeof value !== "object") return value;
  return Object.fromEntries(
    Object.entries(value)
      .filter(([, v]) => v != null)
      .sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0))
      .map(([k, v]) => [k, canonical(v)]),
  );
}

/** Whether `current` differs from the design a run was submitted with, in anything the run's result depends on. */
export function changedSince(submitted: ArchitectureDocument, current: ArchitectureDocument): boolean {
  return JSON.stringify(canonical(simulated(submitted))) !== JSON.stringify(canonical(simulated(current)));
}
