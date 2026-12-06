/**
 * Conversion between the versioned document (what is saved, exported and simulated) and the
 * React Flow graph state the editor manipulates. Layout lives only in `layout`, never in the
 * topology, so moving a node never changes simulation input.
 */
import type { Edge, Node, Viewport } from "@xyflow/react";
import type {
  ArchitectureDocument,
  CalibrationRecord,
  Catalog,
  DocMetadata,
  EdgeConfig,
  HostSpec,
  InputProvenance,
  NodeConfig,
  NodeSpec,
  Objectives,
  Override,
  Pricing,
  ReplayCheck,
  Scenario,
  UpgradeChange,
  Workload,
} from "./types";

/** The name of a design that has none: the API's, and so the one an empty name field stands for. */
export const UNTITLED = "Untitled architecture";

export interface ArchNodeData extends Record<string, unknown> {
  type: string;
  label: string;
  description?: string | null;
  config: NodeConfig;
}

export interface ArchEdgeData extends Record<string, unknown> {
  config: EdgeConfig;
  label?: string | null;
  /** Port names on the components (what the simulation uses); handles only say which side. */
  sourcePort?: string;
  targetPort?: string;
}

export type ArchNode = Node<ArchNodeData, "arch">;
export type ArchEdge = Edge<ArchEdgeData, "arch">;

/** Components can be linked from any of their four sides. */
export type Side = "top" | "right" | "bottom" | "left";
export const SIDES: Side[] = ["top", "right", "bottom", "left"];
export const sideHandle = (side: Side): string => `s-${side}`;

/** The side a handle id names ("s-top"), or null for a plain port name ("out", "miss"). */
export function sideOf(handle: string | null | undefined): Side | null {
  if (!handle || !handle.startsWith("s-")) return null;
  const side = handle.slice(2) as Side;
  return SIDES.includes(side) ? side : null;
}

/** The port a link leaves from / arrives at, whatever side it is drawn on. */
export function edgeSourcePort(e: Pick<ArchEdge, "sourceHandle" | "data">): string {
  return e.data?.sourcePort ?? (sideOf(e.sourceHandle) ? "out" : (e.sourceHandle ?? "out"));
}
export function edgeTargetPort(e: Pick<ArchEdge, "targetHandle" | "data">): string {
  return e.data?.targetPort ?? (sideOf(e.targetHandle) ? "in" : (e.targetHandle ?? "in"));
}

export interface GraphState {
  nodes: ArchNode[];
  edges: ArchEdge[];
  workload: Workload;
  scenarios: Scenario[];
  objectives: Objectives;
  metadata: DocMetadata;
  /** Document fields the editor does not edit directly but must keep (schema 1.1). */
  extras?: DocExtras;
}

/** Kept through edits and saves: auto-sizing off, the host machine, the design's vCPU sibling speed,
 * where inputs came from, the last calibration, where prices come from. */
export interface DocExtras {
  autoSize?: boolean;
  host?: HostSpec | null;
  /** architecture.siblingSpeed (schema 1.11); null: each part's instance family decides. */
  siblingSpeed?: number | null;
  provenance: Record<string, InputProvenance>;
  calibration: CalibrationRecord | null;
  pricing?: Pricing | null;
}

export const SCHEMA_VERSION = "1.12";

/** Whether a schema version is older than another: as tuples of integers, so 1.10 is newer than 1.9. */
export function schemaBefore(version: string, than: string): boolean {
  const parts = (v: string) => v.split(".").map((p) => Number.parseInt(p, 10) || 0);
  const [a, b] = [parts(version), parts(than)];
  for (let i = 0; i < Math.max(a.length, b.length); i++) {
    if ((a[i] ?? 0) !== (b[i] ?? 0)) return (a[i] ?? 0) < (b[i] ?? 0);
  }
  return false;
}

/** A design as a newer schema reads it, and what reading it so changed, by part and setting (ADR-0139). */
export interface Upgraded {
  document: ArchitectureDocument;
  upgrades: UpgradeChange[];
}

/**
 * A design of any schema as the current one reads it: the model's upgrade steps that change a value, in order, each
 * noting what it changed in the engine's words (`upgrade-cases.json` holds the two to the same). The other steps only
 * add settings. The document keeps its schemaVersion: the editor writes the current one when it saves.
 */
export function upgradeDesign(design: ArchitectureDocument): Upgraded {
  const priced = withUnsetApiPrices(design);
  const pinned = withWholeCores(priced.document);
  const floored = withIntervalFloors(pinned.document);
  return { document: floored.document, upgrades: [...priced.upgrades, ...pinned.upgrades, ...floored.upgrades] };
}

/**
 * A design from before schema 1.9 as 1.9 reads it: a third-party API's price per million calls of 0 is left unset,
 * for a saved design wrote the old default out (the model's upgrade step `UnsetApiPrices`, ADR-0081), unless the
 * design's provenance says a person stated it. A design of 1.9 or later, and every other setting, is kept as it is.
 */
export function withUnsetApiPrices(doc: ArchitectureDocument): Upgraded {
  if (!schemaBefore(doc.schemaVersion, "1.9")) return { document: doc, upgrades: [] };
  const stated = (id: string) => {
    const kind = doc.provenance?.[`nodes/${id}/costPerMillionRequests`]?.kind;
    return kind != null && kind !== "illustrative";
  };
  const upgrades: UpgradeChange[] = [];
  const nodes = doc.architecture.nodes.map((n) => {
    if (n.type !== "external_api" || n.config?.costPerMillionRequests !== 0 || stated(n.id)) return n;
    const config = { ...n.config };
    delete config.costPerMillionRequests;
    upgrades.push({
      nodeId: n.id,
      scenarioId: null,
      setting: "costPerMillionRequests",
      message:
        `${n.id}.costPerMillionRequests: 0 left unset by the upgrade to schema 1.9, which reads an older design's 0 as no ` +
        "price set; the API now costs its technology preset's price, or is left out of the cost. Set 0 again if it is free.",
    });
    return { ...n, config };
  });
  return { document: { ...doc, architecture: { ...doc.architecture, nodes } }, upgrades };
}

/**
 * A design from before schema 1.11 as 1.11 reads it: its vCPUs stay whole cores, for before 1.11 a vCPU
 * that set no sibling speed was one (the model's upgrade step `PinWholeCores`, ADR-0091). The design's
 * architecture gets a sibling speed of 1 unless it sets one; its parts are left as they are. A design of 1.11
 * or later, and a document without an architecture, is kept as it is.
 */
export function withWholeCores(doc: ArchitectureDocument): Upgraded {
  const architecture: unknown = doc.architecture;
  const kept = { document: doc, upgrades: [] };
  if (!schemaBefore(doc.schemaVersion, "1.11")) return kept;
  if (!architecture || typeof architecture !== "object" || Array.isArray(architecture) || "siblingSpeed" in architecture) return kept;
  const pinned: UpgradeChange = {
    nodeId: null,
    scenarioId: null,
    setting: "siblingSpeed",
    message:
      "siblingSpeed: set to 1 for the design by the upgrade to schema 1.11, so its vCPUs stay whole cores, as before; " +
      "clear it to count them as hyperthread pairs, the default from 1.11.",
  };
  return { document: { ...doc, architecture: { ...doc.architecture, siblingSpeed: 1 } }, upgrades: [pinned] };
}

/** The intervals schema 1.12 gives a floor: an autoscaler's evaluation, a cluster autoscaler's scan, a cache's snapshots. */
const FLOORED_INTERVALS = ["scaleIntervalS", "scanIntervalS", "snapshotIntervalS"];

/** Their floor, in seconds: a periodic loop runs at most ten times a second. */
const INTERVAL_FLOOR_S = 0.1;

/**
 * A design from before schema 1.12 as 1.12 reads it: a periodic loop's interval above 0 and under 0.1 s, in a part's
 * settings or a scenario's override of them, is raised to 0.1 s (the model's upgrade step `RaiseIntervalFloors`,
 * ADR-0121), and each raise is noted. An interval 1.11 refused, 0 or less, stays as written, so it stays refused. A
 * design of 1.12 or later, and every other setting, is kept as it is, and a design with nothing to raise is returned
 * as it is.
 */
export function withIntervalFloors(doc: ArchitectureDocument): Upgraded {
  if (!schemaBefore(doc.schemaVersion, "1.12")) return { document: doc, upgrades: [] };
  const underTheFloor = (value: unknown): value is number => typeof value === "number" && value > 0 && value < INTERVAL_FLOOR_S;
  const raises = (o: Override) => o.target?.kind === "node" && FLOORED_INTERVALS.includes(o.path) && underTheFloor(o.value);
  const nodeRaises = (n: NodeSpec) => FLOORED_INTERVALS.some((key) => underTheFloor(n.config?.[key]));
  const scenarioRaises = (s: Scenario) => (s.overrides ?? []).some(raises);
  if (!doc.architecture.nodes.some(nodeRaises) && !(doc.scenarios ?? []).some(scenarioRaises)) return { document: doc, upgrades: [] };
  const raised = (where: string, was: number) =>
    `${where}: ${plainSeconds(was)} s raised to ${INTERVAL_FLOOR_S} s by the upgrade to schema 1.12, the shortest interval a periodic loop may have.`;
  const upgrades: UpgradeChange[] = [];
  const nodes = doc.architecture.nodes.map((n) => {
    const floored = FLOORED_INTERVALS.filter((key) => underTheFloor(n.config?.[key]));
    floored.forEach((key) =>
      upgrades.push({ nodeId: n.id, scenarioId: null, setting: key, message: raised(`${n.id}.${key}`, n.config?.[key] as number) }),
    );
    return floored.length === 0 ? n : { ...n, config: { ...n.config, ...Object.fromEntries(floored.map((key) => [key, INTERVAL_FLOOR_S])) } };
  });
  const scenarios = doc.scenarios?.map((s) => {
    if (!scenarioRaises(s)) return s;
    const overrides = s.overrides.map((o) => {
      if (!raises(o)) return o;
      const nodeId = o.target.id ?? "";
      upgrades.push({ nodeId, scenarioId: s.id, setting: o.path, message: raised(`${nodeId}.${o.path} in scenario ${s.id}`, o.value as number) });
      return { ...o, value: INTERVAL_FLOOR_S };
    });
    return { ...s, overrides };
  });
  return { document: { ...doc, architecture: { ...doc.architecture, nodes }, ...(scenarios ? { scenarios } : {}) }, upgrades };
}

/** Seconds as the shortest decimal that reads back as the same number, without an exponent: 0.05, 0.0000001. */
function plainSeconds(value: number): string {
  const text = String(value);
  const exponent = /e-(\d+)$/.exec(text);
  if (!exponent) return text;
  const mantissaDecimals = (text.slice(0, exponent.index).split(".")[1] ?? "").length;
  return value.toFixed(Number(exponent[1]) + mantissaDecimals);
}

/** The provenance of an input, or undefined (then it is assumed or illustrative). */
export function provenanceOf(extras: DocExtras | undefined, path: string): InputProvenance | undefined {
  return extras?.provenance[path];
}

/** JSON values equal up to float noise (the engine's ``same_value``). */
export function sameValue(a: unknown, b: unknown): boolean {
  if (typeof a === "number" && typeof b === "number") {
    return a === b || Math.abs(a - b) <= Math.max(1e-12, 1e-9 * Math.max(Math.abs(a), Math.abs(b)));
  }
  if (Array.isArray(a) && Array.isArray(b)) return a.length === b.length && a.every((x, i) => sameValue(x, b[i]));
  if (a && b && typeof a === "object" && typeof b === "object" && !Array.isArray(a) && !Array.isArray(b)) {
    const ka = Object.keys(a);
    const kb = Object.keys(b);
    return ka.length === kb.length && ka.every((k) => k in b && sameValue((a as Record<string, unknown>)[k], (b as Record<string, unknown>)[k]));
  }
  return a === b;
}

/** Whether a measured input still has the value calibration set. Records without a value
 * (written before schema 1.2 kept it) are taken at their word. */
export function stillMeasured(p: InputProvenance | undefined, current: unknown): boolean {
  return p?.kind === "measured" && (p.value === undefined || p.value === null || sameValue(p.value, current));
}

/** How a replay check's metric reads, and its unit. */
export const REPLAY_METRICS: Record<ReplayCheck["metric"], { word: string; unit: string }> = {
  p50: { word: "p50", unit: "ms" },
  p95: { word: "p95", unit: "ms" },
  p99: { word: "p99", unit: "ms" },
  throughputRps: { word: "throughput", unit: "req/s" },
  cpuCores: { word: "CPU", unit: "cores" },
  memoryMiB: { word: "memory", unit: "MiB" },
};

/** One line on a calibration's replay: the end-to-end p95 and always the largest of all errors
 * (a close p95 can hide a poor p99 or part). Empty when nothing was compared. */
export function replayVerdict(record: CalibrationRecord | null | undefined): string {
  const checks = (record?.replay ?? []).filter((c) => c.error != null);
  if (!checks.length) return "";
  const pct = (e: number) => `${e > 0 ? "+" : ""}${Math.round(e * 100)}%`;
  const worst = checks.reduce((w, c) => (Math.abs(c.error ?? 0) > Math.abs(w.error ?? 0) ? c : w));
  const metric = REPLAY_METRICS[worst.metric]?.word ?? worst.metric;
  const largest = `the largest of ${checks.length} replay errors is ${pct(worst.error ?? 0)} (${worst.label} ${metric})`;
  const e2e = checks.find((c) => c.scope === "end_to_end" && c.metric === "p95");
  if (!e2e || e2e.error == null) return `${largest[0].toUpperCase()}${largest.slice(1)}.`;
  return `The model reproduces the observed p95 within ${Math.round(Math.abs(e2e.error) * 100)}% (${e2e.error > 0 ? "over" : "under"}); ${largest}.`;
}

/** ``extras`` without the provenance of edited inputs (a typed value is no longer measured). */
export function withoutProvenance(extras: DocExtras | undefined, paths: string[], prefixes: string[] = []): DocExtras | undefined {
  if (!extras) return extras;
  const keys = Object.keys(extras.provenance);
  const drop = keys.filter((k) => paths.includes(k) || prefixes.some((p) => k.startsWith(p)));
  if (!drop.length) return extras;
  const provenance = { ...extras.provenance };
  for (const k of drop) delete provenance[k];
  return { ...extras, provenance };
}

export const DEFAULT_OBJECTIVES: Objectives = {
  latencyP95Ms: 300,
  latencyP99Ms: null,
  availability: 0.999,
  minThroughputRps: null,
};

export const DEFAULT_WORKLOAD: Workload = {
  rps: 100,
  durationS: 60,
  warmupS: 10,
  seed: 42,
  readRatio: 0.9,
  arrivalProcess: "poisson",
  pattern: { kind: "constant" },
  keyCount: 100000,
  keySkew: 0.99,
  drainS: null,
  faults: [],
};

const ID_RE = /^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$/;

export function slugify(text: string): string {
  const s = text
    .toLowerCase()
    .replace(/[^a-z0-9_.-]+/g, "-")
    .replace(/^[^a-z0-9]+/, "")
    .replace(/-+$/, "")
    .slice(0, 56);
  return s || "node";
}

export function uniqueId(base: string, existing: Iterable<string>): string {
  const taken = new Set(existing);
  const root = slugify(base);
  if (!taken.has(root)) return root;
  for (let i = 2; ; i++) {
    const candidate = `${root}-${i}`;
    if (!taken.has(candidate)) return candidate;
  }
}

export function isValidId(id: string): boolean {
  return ID_RE.test(id);
}

/**
 * The editor's state of a design of any schema, upgraded to the current one as the API upgrades it, with what the
 * upgrade changed (ADR-0139).
 */
export function fromDocument(design: ArchitectureDocument): GraphState & { viewport: Viewport | null; upgrades: UpgradeChange[] } {
  const { document: doc, upgrades } = upgradeDesign(design);
  const positions = doc.layout?.nodes ?? {};
  const nodes: ArchNode[] = doc.architecture.nodes.map((n, i) => ({
    id: n.id,
    type: "arch",
    position: positions[n.id] ?? { x: (i % 4) * 300, y: Math.floor(i / 4) * 200 },
    data: {
      type: n.type,
      label: n.label || n.id,
      description: n.description ?? null,
      config: n.config ?? {},
    },
  }));
  const sides = doc.layout?.edges ?? {};
  const edges: ArchEdge[] = doc.architecture.edges.map((e) => ({
    id: e.id,
    type: "arch",
    source: e.source,
    target: e.target,
    sourceHandle: sideHandle(sides[e.id]?.sourceSide ?? "right"),
    targetHandle: sideHandle(sides[e.id]?.targetSide ?? "left"),
    data: { config: e.config, label: e.label ?? null, sourcePort: e.sourcePort ?? "out", targetPort: e.targetPort ?? "in" },
  }));
  return {
    nodes,
    edges,
    workload: { ...DEFAULT_WORKLOAD, ...(doc.workload ?? {}) },
    scenarios: doc.scenarios ?? [],
    objectives: { ...DEFAULT_OBJECTIVES, ...(doc.objectives ?? {}) },
    metadata: doc.metadata ?? { name: UNTITLED },
    extras: {
      autoSize: doc.architecture.autoSize,
      host: doc.architecture.host ?? null,
      siblingSpeed: doc.architecture.siblingSpeed ?? null,
      provenance: doc.provenance ?? {},
      calibration: doc.calibration ?? null,
      pricing: doc.pricing ?? null,
    },
    viewport: doc.layout?.viewport ?? null,
    upgrades,
  };
}

export function toDocument(state: GraphState, viewport?: Viewport | null): ArchitectureDocument {
  const round = (v: number) => Math.round(v * 10) / 10;
  return {
    schemaVersion: SCHEMA_VERSION,
    kind: "archsim.architecture",
    // the name as it is saved: the API reads no design with an empty one, and trims the others
    metadata: { ...state.metadata, name: state.metadata.name.trim() || UNTITLED },
    architecture: {
      nodes: state.nodes.map((n) => ({
        id: n.id,
        type: n.data.type,
        label: n.data.label,
        description: n.data.description ?? null,
        config: n.data.config,
      })),
      edges: state.edges.map((e) => ({
        id: e.id,
        source: e.source,
        sourcePort: edgeSourcePort(e),
        target: e.target,
        targetPort: edgeTargetPort(e),
        label: e.data?.label ?? null,
        config: e.data?.config ?? defaultEdgeConfigFallback(),
      })),
      ...(state.extras?.autoSize === false ? { autoSize: false } : {}),
      ...(state.extras?.host ? { host: state.extras.host } : {}),
      ...(typeof state.extras?.siblingSpeed === "number" ? { siblingSpeed: state.extras.siblingSpeed } : {}),
    },
    workload: state.workload,
    scenarios: state.scenarios,
    objectives: state.objectives,
    layout: {
      nodes: Object.fromEntries(
        state.nodes.map((n) => [n.id, { x: round(n.position.x), y: round(n.position.y) }]),
      ),
      ...edgeSides(state.edges),
      viewport: viewport ? { x: round(viewport.x), y: round(viewport.y), zoom: viewport.zoom } : null,
    },
    ...(state.extras && Object.keys(state.extras.provenance).length ? { provenance: state.extras.provenance } : {}),
    ...(state.extras?.calibration ? { calibration: state.extras.calibration } : {}),
    ...(state.extras?.pricing && state.extras.pricing.provider !== "generic" ? { pricing: state.extras.pricing } : {}),
  };
}

/** Only links drawn on non-default sides are recorded, so plain documents stay unchanged. */
function edgeSides(edges: ArchEdge[]): { edges?: NonNullable<ArchitectureDocument["layout"]["edges"]> } {
  const out: NonNullable<ArchitectureDocument["layout"]["edges"]> = {};
  for (const e of edges) {
    const s = sideOf(e.sourceHandle) ?? "right";
    const t = sideOf(e.targetHandle) ?? "left";
    if (s !== "right" || t !== "left") out[e.id] = { sourceSide: s, targetSide: t };
  }
  return Object.keys(out).length ? { edges: out } : {};
}

function defaultEdgeConfigFallback(): EdgeConfig {
  return { requestTypes: ["read", "write"], latencyMs: { kind: "constant", value: 0.5 } };
}

/** Default config for a new link, taken from the catalog's edge field defaults. */
export function defaultEdgeConfig(catalog: Catalog | null, requestTypes: EdgeConfig["requestTypes"]): EdgeConfig {
  const cfg: Record<string, unknown> = {};
  for (const f of catalog?.edgeFields ?? []) cfg[f.key] = structuredClone(f.default);
  return {
    ...defaultEdgeConfigFallback(),
    ...(cfg as Partial<EdgeConfig>),
    requestTypes,
  };
}

/** Read a possibly nested config value by dotted path. */
export function getPath(obj: unknown, path: string): unknown {
  let cur: unknown = obj;
  for (const p of path.split(".")) {
    if (cur == null || typeof cur !== "object") return undefined;
    cur = (cur as Record<string, unknown>)[p];
  }
  return cur;
}

/** Immutably set a nested value by dotted path. */
export function setPath<T extends Record<string, unknown>>(obj: T, path: string, value: unknown): T {
  const [head, ...rest] = path.split(".");
  if (rest.length === 0) return { ...obj, [head]: value };
  const child = (obj[head] ?? {}) as Record<string, unknown>;
  return { ...obj, [head]: setPath(child, rest.join("."), value) };
}
