# Architecture

ArchSim has three layers with stable contracts between them. Each can be developed and
tested on its own. Why it is built this way, decision by decision, is in the
[architecture decision records](adr/README.md).

```mermaid
flowchart LR
  subgraph web["apps/web (Next.js)"]
    UI["Studio: Design / Test / Results<br/>canvas, technology library, replay timeline,<br/>scorecard, trade-offs, exports"]
    Store["Zustand store<br/>(document, history, runs)"]
    Proxy["/api/v1/* route handler<br/>(proxy to ARCHSIM_API_URL)"]
  end
  subgraph app["archsim-app (Java, Spring Boot): one jar, started as api, worker or migrate"]
    Controllers["api: controllers for projects, runs, workspaces,<br/>reviews, shares, sign-in, tokens, calibration"]
    Replay["api: ReplayPool<br/>(a calibration's replay on platform threads)"]
    Worker["worker: claims, leases, a thread per run"]
    Repos["repositories (JdbcClient)<br/>+ Flyway migrations"]
  end
  subgraph jengine["archsim-engine + archsim-model (Java)"]
    Model["the document, read and checked"]
    JEngine["sizing, cost, review, compare,<br/>exports, imports, calibration"]
    Sim["simulator: kernel, components, metrics"]
  end
  DB[("PostgreSQL")]
  UI --> Store --> Proxy --> Controllers
  Controllers --> JEngine --> Model
  Controllers --> Replay --> Sim
  Controllers --> Repos --> DB
  Worker --> Repos
  Worker --> Sim --> Model
```

## Layers

### CLI (`archsim-cli`)

The `archsim` command ([`archsim-cli/README.md`](../archsim-cli/README.md)) runs the engine without
the API or a database: `validate`, `run`, `analyze`, `compare`, `calibrate`, `import`, `export`,
`check`, `catalog` and `schema`. `check` is the CI check behind the `archsim-check` GitHub Action
([`ci.md`](ci.md)). Its output lines and exit codes are a contract that scripts rely on
([ADR-0055](adr/0055-the-java-clis-output-contract.md)).

### MCP server (`archsim-mcp`)

A stdio [MCP](https://modelcontextprotocol.io) server on the official MCP Java SDK
([`archsim-mcp/README.md`](../archsim-mcp/README.md)). It calls the engine directly: tools to list,
validate, analyze, simulate, compare, sweep, export, import and calibrate, and resources for the
templates, the JSON Schema and the simulation model. See [`agents.md`](agents.md).

### API (`archsim-app`)

A Spring Boot application ([`archsim-app/README.md`](../archsim-app/README.md)). It stores
projects, runs, workspaces, reviews and share links in PostgreSQL, with SQL written by hand
(`JdbcClient`) and a schema Flyway owns. It reads documents with `archsim-model` and analyzes,
compares, exports, imports and calibrates them with `archsim-engine`, in its own process. It also
handles sign-in, roles, CSRF, rate limits and the outbound policy for the Prometheus servers a
calibration names.

The API only queues runs; the workers simulate them. The one simulation the API runs itself is a
calibration's replay, on a pool of replay threads
([ADR-0054](adr/0054-replay-calibrations-on-a-pool-of-platform-threads.md)). Every endpoint is
under `/api/v1` ([`api.md`](api.md)), with OpenAPI at `/api/v1/openapi.json` and interactive docs
at `/api/v1/docs`.

### Engine (`archsim-engine`)

A plain Java library over `archsim-model`, with no framework
([`archsim-engine/README.md`](../archsim-engine/README.md)). It holds two kinds of code:

- what ArchSim works out without simulating: sizing, cost and pricing, the instant estimate, the
  design review, confidence, comparisons, exports, importers and calibration;
- the discrete-event simulator and the report it writes ([engine internals](engine-internals.md)).

The current version is `EngineVersions.ENGINE`; the [changelog](../CHANGELOG.md) says what each
version changed. Its tests hold it to the runs and files the Python engine 0.16.0 recorded before
the Java port replaced it ([parity/README.md](../parity/README.md)), so a change to results shows
up as a failing test.

### Workers (`archsim-app`'s `worker` role)

`archsim-app worker` processes take the runs the API queues in PostgreSQL and simulate each on a
thread of their own ([ADR-0053](adr/0053-simulate-runs-in-the-java-apps-worker-role.md)). Run as
many as you need, on any host that reaches the database, each with a heap sized for the runs it
takes at once ([archsim-app's README](../archsim-app/README.md#the-workers-heap)). The
[run lifecycle](#run-lifecycle) below says how.

### Web app (`apps/web`)

A Next.js App Router application ([`apps/web/README.md`](../apps/web/README.md)). The browser
talks only to its own origin (`/api/v1/*`); a route handler forwards those requests to the API at
`ARCHSIM_API_URL` (default `http://127.0.0.1:8000`). The editor keeps the working document in a
Zustand store and renders it with React Flow. The technology library, the inspector forms and the
presets are built from the component catalog, `GET /api/v1/components`.

Domain rules live in the engine, not the web app, so the CLI, the API and the web app give the same
answers. Auto sizes, cost estimates and the design review come from `POST /api/v1/analyze` and from
each run's report; exports come from `POST /api/v1/export`. Objective checks, replay events and
load-sweep analysis still have TypeScript copies in `apps/web/src/lib/`; moving the web app onto
the engine's `slo` and `sweep` is open. Simulations only ever run in the engine.

## The document: four separate concerns

A project is one versioned JSON document (details in [`schema.md`](schema.md)):

| Section | Meaning | Affects simulation? |
| --- | --- | --- |
| `architecture` | Typed nodes and routing edges: what exists and how requests flow. | yes |
| `workload` | Traffic: RPS, pattern, duration, warm-up, seed, read/write mix, keyspace. | yes |
| `scenarios` | Named lists of overrides applied on top of the base document. | when selected |
| `layout` | Node positions and viewport. | never |

Node `config` objects are validated by the component model registered for the node `type`,
so the document schema itself does not depend on the component catalog.

## Component registry

Every component type is a `ComponentSpec` (`archsim-model`'s `io.archsim.model.component`)
registered in a `ComponentRegistry`; `StandardComponents.registry()` holds ArchSim's own:

- **ports** (`Port`): direction, accepted/emitted request types (`read`, `write`), min and max
  number of links;
- **config**: a record whose fields carry UI metadata in `@Ui` hints (unit, group, assumption
  flag, conditional visibility), with the type's description, presets and what it models in its
  `catalog/<type>.json` ([ADR-0031](adr/0031-component-catalog-facts-and-presentation.md));
- **validation**: `emittedTypes()` for request-type routing and `validate()` for type-specific
  rules;
- **runtime**: `archsim-engine`'s `components` package, whose `RuntimeComponent` the simulator
  builds for each part from its config, its steps run by the event kernel.

`ComponentCatalog` turns all of this into JSON for the UI (`GET /api/v1/components`). Adding a
component therefore needs no API or frontend changes; see
[`extending-components.md`](extending-components.md).

## Run lifecycle

```mermaid
sequenceDiagram
  participant B as Browser
  participant A as API
  participant D as Database
  participant W as Worker (any instance)
  participant R as Run thread (one per run)
  B->>A: POST /projects/{id}/runs {scenarioId, document?}
  A->>A: prepare in archsim-engine (migrate, resolve scenario, validate, size check)
  alt invalid or too large
    A-->>B: 422 {message, issues[]}
  else ok
    A->>D: insert run (status=queued, input snapshot)
    A-->>B: 202 run
  end
  W->>D: claim: status=running, lease_owner=W, lease 30 s, attempts+1
  W->>R: simulate the run
  loop while it simulates
    R-->>W: progress after each chunk
    W->>D: progress (at most once a second)
    W->>D: heartbeat every 2 s: renew lease, read cancel requests
  end
  R-->>W: report
  W->>D: status=succeeded + report JSON + digests (only while W holds the lease)
  B->>A: GET /runs/{id} (polling)
  B->>A: GET /runs/{id}/report
```

- **States:** `queued -> running -> succeeded | failed | cancelled`.
- **Validation first.** A run is only created if the document resolves and validates, and the
  expected number of requests is under `ARCHSIM_MAX_REQUESTS`. Errors come back immediately as
  `422` with structured issues.
- **Unsaved edits.** A run request may include the current (unsaved) document. It is stored
  with the run, so results stay reproducible without forcing a save.
- **Progress** is simulated time divided by total simulated time, told after each of a run's 200
  chunks. The worker writes it to the database at most once per second; the API reads it from
  there, so any instance can answer.
- **Queue** (`archsim-app`'s `worker` package): the run row is the job. A worker claims as many
  queued runs as it has free slots, one claim at a time under a PostgreSQL advisory lock. The
  order: other workspaces' runs before a sandbox's, then each workspace's oldest run before any
  workspace's second, then oldest first. No workspace goes over its cap of runs at once. A run
  already started is never stopped for another.
- **Leases.** A claimed run is leased for 30 s and the lease is renewed every heartbeat (2 s).
  Progress and the outcome are written only while the worker holds the lease, so a worker that
  lost a run cannot overwrite the one that took it over.
- **Threads and heap.** Each run simulates on a platform thread of its worker, never a virtual
  one. The runs share the worker's heap, and the worker runs with `-XX:+ExitOnOutOfMemoryError`:
  a run that exhausts the heap stops the worker, and the reaper settles its runs as below.
- **Cancellation.** A queued run is cancelled at once, by any API instance. A running one gets
  `cancel_requested_at`; its worker sees it at the next heartbeat and asks the run to stop, which
  it does at its next check (every 4,096 events and after each chunk). A run still going
  `ARCHSIM_CANCEL_GRACE_SECONDS` (10 s) later is written `cancelled`.
- **Limits.** `ARCHSIM_MAX_CONCURRENT_RUNS` runs per worker (default: cores less one). Each run
  has a budget of events (100 per request its limit allows, at least a million), a budget of
  200,000 calls in flight, and a wall-clock limit, `ARCHSIM_MAX_WALL_SECONDS`
  ([ADR-0120](adr/0120-end-a-run-at-a-budget-of-events-and-calls-in-flight.md)). The simulator
  checks them at the same points as a cancel. 30 s past the wall-clock limit the worker writes
  the run `failed`; its slot stays taken until its thread ends.
- **Workers that stop.** A worker stopped with SIGTERM or Ctrl+C claims no more runs and gives
  its runs back to the queue without counting the attempt (15 s at most). A worker that dies
  stops renewing its leases. Every worker reaps expired leases every 10 s and at start-up: a run
  is requeued after its first attempt, `failed` after its second ("The simulation worker stopped
  unexpectedly…"), and `cancelled` if a cancel was requested. Workers silent for an hour leave
  `job_workers`.
- **No orphans:** a run is a thread of its worker's process and ends with it.
- **Reproduce:** `POST /runs/{id}/rerun` re-simulates the stored input with the same scenario
  and seed. Equal `resultDigest` values confirm reproducibility.

## Persistence model

The tables a run goes through (the others hold people, workspaces, reviews and share links):

**`projects`** - `id`, `name`, `description`, `document` (JSON/JSONB), `schema_version`,
`revision`, timestamps. `revision` increments on each update; clients can send
`expectedRevision` and receive `409 Conflict` if someone else saved in between (optimistic
concurrency). The editor then asks which version to keep: theirs, yours, or yours as a copy
([ADR-0112](adr/0112-end-a-save-conflict-with-a-choice-their-version-this-one-or-a-copy.md)).
Documents that are schema-valid but fail graph validation (for example a missing
link) can be saved, so work in progress is never lost; they cannot be simulated until fixed.

**`simulation_runs`** - status, progress, error, seed, engine version, input/result digests, a
small denormalised `summary` for fast listing, timestamps, the `design_digest` of the design it
simulates, plus one large **deferred** column, `report` (the full result), which is not loaded
when listing runs. The report is written once, when the run finishes. Deleting a project deletes
its runs (`ON DELETE CASCADE`). Queue columns: `attempts`, `lease_owner`, `lease_expires_at`,
`cancel_requested_at`, with an index on `(status, created_at)`. `upgrades` keeps what upgrading
the run's design to the current schema changed, which the worker notes in the report; NULL when
nothing changed ([ADR-0139](adr/0139-say-what-upgrading-a-design-changed.md)).

**`run_designs`** - each design a run simulates, upgraded to the current schema, stored once under
its `digest` (SHA-256 of its `jsonb` text) however many runs refer to it. A trigger deletes a
design with the last run that refers to it, whatever deletes the runs
([ADR-0110](adr/0110-store-a-runs-design-once-per-digest-and-delete-it-with-its-last-run.md)).

**`job_workers`** - one row per worker: host, process id, slots, runs in flight, status
(`running` or `draining`) and its latest heartbeat.

Flyway owns the schema (`archsim-app/src/main/resources/db/migration/`). Documents are `JSONB`. A
database still on an Alembic revision below 0008 must first upgrade from the tag `alembic-0008`
([ADR-0063](adr/0063-retire-alembic-older-databases-upgrade-from-a-tag.md)).

## Determinism and provenance

Every report carries `provenance`: engine, schema and report versions, seed, scenario id and
name, the exact overrides applied, `inputDigest` (SHA-256 of the canonical resolved input) and
`resultDigest` (SHA-256 of the canonical results). The same input, scenario, seed and engine
version produce the same `resultDigest` on every platform, because the simulator takes its
transcendental functions from `StrictMath`
([ADR-0050](adr/0050-one-report-per-seed-with-pythons-digest-definitions.md)). See
[`simulation-model.md`](simulation-model.md#determinism).
