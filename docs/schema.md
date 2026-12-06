# Architecture document format

An ArchSim project is one human-readable JSON document. It is what the editor saves, what
`GET /api/v1/projects/{id}/export` downloads and what `POST /api/v1/projects/import` accepts.
The JSON Schema is served at `GET /api/v1/schema/architecture` and printed by `archsim schema`.
The records are in `archsim-model`'s `io.archsim.model.document`
([archsim-model/README.md](../archsim-model/README.md)).

Conventions: keys are camelCase; unknown keys are rejected; times in component and link
settings are **milliseconds** (`...Ms`), workload times are **seconds** (`...S`), rates are
requests per second.

A number may also be written as a numeric string (`"1.5"`, `"1_000"`). A number that is not
finite is refused where it stands, with "Input should be a finite number": the words `nan`, `inf`
and `infinity` in any case, and a number with a fraction or an exponent too large for a double
(`1e999`), as a number or as a string
([ADR-0103](adr/0103-refuse-a-number-that-is-not-finite-when-a-design-is-read.md)). A whole number
too large for a double, written as a JSON number, is "Input should be a valid number". For "no
limit", leave the setting out where it is optional, or give a large number.

## Annotated example

A trimmed version of `examples/cache-aside-starter.json` (comments are not valid JSON; they
are here for explanation only):

```jsonc
{
  "schemaVersion": "1.12",                // required; drives upgrades
  "kind": "archsim.architecture",
  "metadata": { "name": "Cache-aside web API", "description": "...", "tags": ["starter"] },

  "architecture": {                        // topology: what exists, how requests flow
    "nodes": [
      { "id": "clients", "type": "traffic_source", "label": "Clients",
        "config": { "timeoutMs": 2000, "maxAttempts": 1 } },
      { "id": "api", "type": "service", "label": "API Servers",
        "config": { "replicas": 2, "workersPerReplica": 4, "queueCapacity": 50,
                    "serviceTimeMs": { "kind": "lognormal", "median": 8, "p95": 25 } } },
      { "id": "cache", "type": "cache", "label": "Redis Cache",
        "config": { "hitModel": "fixed_ratio", "hitRatio": 0.8 } },
      { "id": "db", "type": "database", "label": "PostgreSQL",
        "config": { "maxConnections": 20 } }
    ],
    "edges": [
      { "id": "clients-api", "source": "clients", "target": "api",
        "config": { "requestTypes": ["read", "write"],
                    "latencyMs": { "kind": "lognormal", "median": 15, "p95": 40 } } },
      { "id": "api-cache", "source": "api", "target": "cache",   // lookups + invalidations
        "config": { "requestTypes": ["read", "write"], "timeoutMs": 250, "order": 1,
                    "continueOnFailure": true } },  // cache down: reads go to the DB instead
      { "id": "api-db", "source": "api", "target": "db",         // cache-aside: the API reads
        "config": { "requestTypes": ["read", "write"], "order": 0,  // the DB itself on a miss;
                    "readsOnMiss": true } }                         // writes go to the DB first
    ]
  },

  "workload": { "rps": 400, "durationS": 60, "warmupS": 10, "seed": 42, "readRatio": 0.9 },

  "scenarios": [                            // replayable variants of the base document
    { "id": "three-api-replicas", "name": "3 API replicas",
      "overrides": [ { "target": { "kind": "node", "id": "api" },
                       "path": "replicas", "value": 3 } ] }
  ],

  "layout": {                               // rendering only; never affects results
    "nodes": { "clients": { "x": 0, "y": 160 }, "api": { "x": 560, "y": 160 } }
  }
}
```

Omitted config fields take the component defaults. When a document is simulated, defaults are
materialised and the fully resolved document is stored in the report's `input`.

## Top level

| Field | Type | Notes |
| --- | --- | --- |
| `schemaVersion` | string | Required, `MAJOR.MINOR`. Older versions are upgraded; newer ones are rejected ([Versioning and migrations](#versioning-and-migrations)). |
| `kind` | `"archsim.architecture"` | |
| `metadata` | object | `name` (1-120 chars), `description`, `tags` (max 20). |
| `architecture` | object | `nodes` (max 200), `edges` (max 1,000), `autoSize` (default true), and two optional CPU settings: `host`, the one machine every part with a CPU size runs on, and `siblingSpeed`, how the vCPUs of every part that sets none count ([CPU threads that slow each other down](simulation-model.md#cpu-threads-that-slow-each-other-down-schema-17)). |
| `workload` | object | See below. Every field has a default. |
| `scenarios` | array | Max 50. |
| `objectives` | object | Service-level objectives (see below). Optional; defaults apply. |
| `layout` | object | Rendering only: `nodes: {id: {x, y}}`, optional `edges: {id: {sourceSide, targetSide}}` (each `top`, `right`, `bottom` or `left`: where a link attaches on the canvas) and optional `viewport: {x, y, zoom}`. |
| `provenance` | object | Where inputs came from, keyed by path: `nodes/<id>/<config key>`, `edges/<id>/<config key>` or `workload/<field>`. Each: `kind` (`measured`, `assumed`, `illustrative`), `source`, `query`, `timeRange`, `fitError`, `fittedAt`, `note`, and `value`, the value calibration set: the input counts as measured only while it still has that value. Inputs without an entry are classified when the design is analysed ([calibration.md](calibration.md#where-inputs-come-from-provenance)). |
| `calibration` | object or null | The last calibration from telemetry: `at`, `source`, `timeRange`, `inputs` (how many were set), `replay` (observed against simulated: `scope`, `id`, `label`, `metric` (`p50`, `p95`, `p99`, `throughputRps`, `cpuCores`: the mean CPU in use over all replicas, `memoryMiB`: the memory peak per replica), `observed`, `simulated`, `error`), `replayDigest`, `notes` ([calibration.md](calibration.md)). |
| `pricing` | object | Where prices come from: `provider` (`generic`, the default: illustrative rates; or a price snapshot's provider), `region`, `purchaseOption` (`on_demand`), `families` (instance families to snap to), `burstable` (`auto`, the default, or `never`: whether a light part may run on a burstable t4g type), `snapshotDate` (optional `YYYY-MM-DD`: exactly that snapshot, never a newer one) and `snapshotSha256` (optional, with `snapshotDate`: the snapshot's content hash). `burstable: auto` and unset `snapshotDate`/`snapshotSha256` are left out of the JSON. A run's `input.pricing` records the snapshot used ([pricing.md](pricing.md)). |

## Nodes

| Field | Type | Notes |
| --- | --- | --- |
| `id` | string | Unique; letters, digits, `_`, `.`, `-`; max 64 chars; starts with a letter or digit. |
| `type` | string | A component type of the catalog, such as `service`, `cache` or `database`. A design needs at least one client group (`traffic_source`, `mobile_app`, `web_client` or `api_consumer`); several split the workload by their `trafficShare`. |
| `label` | string | Display name, max 120. |
| `description` | string? | |
| `config` | object | Validated by the component type. `GET /api/v1/components` (`archsim catalog`) lists each type's fields, units, ranges and defaults; [simulation-model.md](simulation-model.md#components) says what they model. |

## Edges (links)

| Field | Type | Default | Notes |
| --- | --- | --- | --- |
| `id` | string | | Same rules as node ids. |
| `source`, `target` | string | | Node ids. |
| `sourcePort` | string | `"out"` | Must be an output port of the source (the cache's miss port is `"miss"`, for read-through caching). |
| `targetPort` | string | `"in"` | Must be an input port of the target. |
| `label` | string? | | |
| `config.requestTypes` | `["read" \| "write"]` | both | Which requests use this link. Drives routing (e.g. reads to the cache, writes to the database). |
| `config.latencyMs` | distribution | constant 0.5 | One-way network latency, applied to the request and again to the response. |
| `config.timeoutMs` | number? | none | Per-attempt time the caller waits (max 600,000). Ignored on the link from the traffic source. |
| `config.maxAttempts` | integer 1-5 | 1 | Attempts including retries. Ignored on the link from the traffic source. |
| `config.retryBackoffMs` | number | 50 | Backoff before the first retry; doubles each retry. |
| `config.order` | integer | 0 | Call order when a service calls several links for the same request (lower first). |
| `config.readsOnMiss` | boolean | false | Cache-aside, on a service's link to a data store: reads use it only after the service's cache lookup missed (or failed on a link that carries on), and the value is then written back to the cache. Writes on the link are always sent. |
| `config.continueOnFailure` | boolean | false | On a service's link: if the call still fails after its attempts, the request carries on. A failed cache lookup counts as a miss (reads go to the `readsOnMiss` links; with none, the read fails); a failed invalidation is skipped. |

## Distributions

Used for service times and latencies, always in milliseconds:

| `kind` | Fields | Notes |
| --- | --- | --- |
| `constant` | `value` | |
| `exponential` | `mean` | Memoryless; standard deviation equals the mean. |
| `uniform` | `min`, `max` | `max >= min`. |
| `lognormal` | `median`, `p95` | `p95 >= median`. Right-skewed; a common shape for handler times. |
| `empirical` | `quantiles` | A measured quantile table `[[p, ms], ...]`: `p` rises strictly from 0 to 1 (both included), values never fall; linear between points. Written by calibration. |

## Workload

| Field | Type | Default | Notes |
| --- | --- | --- | --- |
| `rps` | number 0-100,000 | 100 | Baseline offered load. |
| `durationS` | number (0, 3600] | 60 | Arrival window. |
| `warmupS` | number | 10 | Excluded from summary statistics; must be shorter than `durationS`. |
| `seed` | integer 0-2^32-1 | 42 | Reproducibility. |
| `readRatio` | number 0-1 | 0.9 | Fraction of reads. |
| `arrivalProcess` | `"poisson"` \| `"deterministic"` | `"poisson"` | Random vs evenly spaced arrivals. |
| `pattern` | object | `{"kind": "constant"}` | `constant`; `ramp {startRps, endRps}` (replaces `rps`); `burst {burstRps, startS, durationS}` (burst must start inside `durationS`); `trace {points: [[t, rps], ...], source}` (a replayed rate curve from `t = 0`, linear between points, flat after the last; written by calibration). |
| `keyCount` | integer 1-1,000,000 | 100,000 | Distinct keys (used by TTL caches). |
| `keySkew` | number 0-3 | 0.99 | Zipf exponent of key popularity (0 = uniform). |
| `drainS` | number 0-600? | automatic | Time after arrivals stop for in-flight requests to finish. |
| `faults` | array (max 20) | `[]` | Faults injected during the run (chaos experiments), see below. |
| `peakHoursPerMonth` | number 0-730 | 0 | Hours a month the traffic runs at the pattern's peak (a burst's rate, a ramp's high end, a trace's highest point), for the monthly cost only; the rest of the 730 hours runs at the base load ([What a month is](pricing.md#what-a-month-is)). Left out of the JSON while 0. |

### Faults

| Field | Type | Default | Notes |
| --- | --- | --- | --- |
| `id` | string | | Unique within the workload. |
| `kind` | `"outage"` \| `"slowdown"` \| `"latency"` | | |
| `target` | string | | Node id for `outage`/`slowdown` (not the traffic source); edge id for `latency`. |
| `startS` | number 0-3600 | | Start, in simulated seconds. Must be inside the run. |
| `durationS` | number (0, 3600] | | Length of the window. A window that runs past the end of the run is clipped (warning). |
| `factor` | number 1-100 | 4 | `slowdown`: service/processing times sampled at the target are multiplied by this. |
| `extraMs` | number 0-60,000 | 200 | `latency`: added to every one-way traversal of the link. |
| `label` | string? | | |

An `outage` makes the target refuse every call that reaches it inside the window (rejection
reason `outage`, counted at the target); work already in progress finishes. Faults live in the
workload so a scenario can carry an experiment: override `faults` with a list.

## Objectives

| Field | Type | Default | Notes |
| --- | --- | --- | --- |
| `latencyP95Ms` | number? | 300 | p95 end-to-end latency target. |
| `latencyP99Ms` | number? | none | p99 target. |
| `availability` | number 0-1? | 0.999 | Minimum share of requests that succeed in the measured window. |
| `minThroughputRps` | number? | none | Minimum successful requests per second. |
| `messageAgeP95Ms` | number? | none | The p95 age of a message when a consumer has processed it, at the design's slowest queue. Judges only a design with a queue. Left out while unset. |

Objectives never change the simulation; the UI evaluates runs against them (scorecard, error
budget, breach markers on the replay timeline, experiment verdicts). `null` disables a target.
In a design with a queue, `availability` counts a request that was answered but lost a message
it published (dead-lettered, or dropped when published) as failed
([ADR-0084](adr/0084-judge-asynchronous-designs-by-their-messages-too.md)).

## Scenarios and overrides

| Field | Type | Notes |
| --- | --- | --- |
| `id` | string | Same rules as node ids. |
| `name` | string | 1-120 chars. |
| `description` | string? | |
| `overrides` | array (max 100) | Applied in order to the base document. |
| `overrides[].target` | `{kind: "node" \| "edge", id}` or `{kind: "workload"}` | |
| `overrides[].path` | string | Dotted path inside the node/edge `config` or the workload, e.g. `replicas`, `serviceTimeMs.median`, `pattern`, `pattern.burstRps`. |
| `overrides[].value` | any JSON | Replaces the value at `path`. The result is validated like any document. |

Overrides referring to a missing node, edge or field are rejected with
`scenario.invalid_override`. The run's report records the scenario id, name and the exact
overrides in `provenance`.

## Versioning and migrations

`schemaVersion` is `MAJOR.MINOR`. The current one is `ArchitectureDocument.SCHEMA_VERSION`, which
`GET /api/v1/meta` reports as `schemaVersion`. Import always upgrades; export always writes the
current version.

On load, `Upgrades.toCurrent` (`archsim-model`'s `io.archsim.model.upgrade`,
[ADR-0023](adr/0023-upgrade-chain-on-the-json.md)) applies the steps of `Upgrades.CHAIN` one at a
time (`1.0 -> 1.1 -> ...`) and records a note for each. A document without `schemaVersion`, from a
newer schema, or with no upgrade path is rejected with a clear message instead of being guessed
at.

Most steps only add optional settings, so they load an older document unchanged. Three change
values:

- **1.8 to 1.9** leaves a third-party API's `costPerMillionRequests` of 0 unset, unless the
  design's provenance records it as `measured` or `assumed`. Before 1.9 the price defaulted to 0
  and a saved design wrote it out, so a 0 cannot be told from a price nobody set. Unset, the API
  costs its technology preset's price or is not priced ([pricing.md](pricing.md)); type 0 again
  for an API that is free.
- **1.10 to 1.11** counts a vCPU as a hyperthread by default
  ([ADR-0091](adr/0091-count-a-vcpu-as-a-hyperthread-unless-the-design-or-its-instance-family-says-otherwise.md)),
  and writes `architecture.siblingSpeed: 1` into an older design so it keeps its results and the
  digest of a run's result. The exception is an auto-sized part that sets its own `siblingSpeed`:
  it is sized for its hyperthreads, so its size, cost and runs change. Clear
  `architecture.siblingSpeed` (the editor's design overview, "Use the default") to put the design
  on the default.
- **1.11 to 1.12** runs a periodic loop at most ten times a second
  ([ADR-0121](adr/0121-run-a-periodic-loop-at-most-ten-times-a-second.md)): a service's
  `scaleIntervalS`, a Kubernetes cluster's `scanIntervalS` and a cache's `snapshotIntervalS` are
  at least 0.1 s. The step raises one above 0 and under 0.1 s, in a part's settings or a scenario's
  override of them, to 0.1 s, and keeps every other value. An interval of 0 or less stays refused.
  One written as text stays as written, and is refused when under 0.1 s: a design ArchSim saved
  writes its numbers as numbers.

Each of the three notes every value it changes, by part and setting (`Upgraded.changes`,
[ADR-0139](adr/0139-say-what-upgrading-a-design-changed.md)), and ArchSim says so where the design
is loaded: the web app in a notice when it opens or imports one; the API as `upgrades`
(`{nodeId, scenarioId, setting, message}`) on `/validate`, valid or not, and on a project made or
saved; the CLI on standard error, a `note:` line each, as each command reads the design; the MCP
server's `validate_design` and `simulate` as `upgrades`; and a run's report, queued through the
API or not, at the end of `assumptions.modelNotes`.

A schema change bumps `ArchitectureDocument.SCHEMA_VERSION`, adds an `Upgrade` step at the end of
`Upgrades.CHAIN` that upgrades the raw JSON, and adds a test that an old document still loads
([CONTRIBUTING.md](../CONTRIBUTING.md#changing-simulation-semantics)). Never change the meaning of
an existing field without an upgrade step.
