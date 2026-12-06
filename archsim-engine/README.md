# archsim-engine

The engine, as a plain Java library over [`archsim-model`](../archsim-model/README.md): what
ArchSim works out from a design without simulating it, the discrete-event simulator, and what it
reads from a run's report. The API, the workers, the CLI, the MCP server and the benchmark harness
all call it in process. How a run works in code: [engine internals](../docs/engine-internals.md).

The current version is `EngineVersions.ENGINE` (`version` package). Bump it with any change that can
alter a result for the same design and seed
([CONTRIBUTING](../CONTRIBUTING.md#changing-simulation-semantics)).

## Rules the build enforces

`ArchitectureTests` fails the build if any of these breaks:

- No framework or database classes: the engine is a library
  ([ADR-0012](../docs/adr/0012-separate-model-and-engine-modules.md)).
- One HTTP client, `calibration.prometheus.http`, for calibrating from a live Prometheus
  ([ADR-0057](../docs/adr/0057-move-the-prometheus-client-into-the-engine.md)).
- One way to the file system, the `files` package
  ([ADR-0059](../docs/adr/0059-read-files-as-python-did-in-the-engine.md)).
- The `kernel` uses nothing else from the engine or the model
  ([ADR-0048](../docs/adr/0048-keep-simpys-order-of-events.md)).
- Transcendental functions come from `StrictMath`, so a report is the same on every platform
  ([ADR-0050](../docs/adr/0050-one-report-per-seed-with-pythons-digest-definitions.md)).
- No cycles between packages.

Some code copies Python 3.12 on purpose: rounding, summing, number formatting, JSON and YAML
reading, the Mersenne Twister and SimPy's order of events (`numeric`, `text`, `yaml`, `random`,
`kernel`). The tests compare the engine with data the Python engine recorded
([parity](../parity/README.md)), so these must keep matching it. Don't replace them with Java
idioms.

## Packages

Before a run, without simulating:

| Package | What |
| --- | --- |
| `analysis` | `DesignAnalyzer`: sizes, cost, review, instant estimate and confidence (`POST /analyze`) |
| `run` | `RunPreparer`: resolve, validate and count a run's requests against its limit |
| `scenario` | `ScenarioResolver`: a design or one of its scenarios, defaults filled in, prices pinned, specs sized |
| `sizing` | `AutoSizer`: each part's CPU, memory and storage for the design's peak |
| `load` | `LoadEstimator`: the load each part carries |
| `estimate` | `InstantEstimator`: queueing formulas at the peak, without a run |
| `review` | `DesignReview`: the design linter (single points of failure, missing timeouts, ...) |
| `cost`, `pricing` | the monthly cost, and instance types from price snapshots |
| `host` | a shared host machine, and how a part's vCPUs count |
| `provenance`, `technology`, `confidence` | where each input came from, technology tiers, how far a result can be trusted |

The simulator:

| Package | What |
| --- | --- |
| `simulator` | `Simulator`, the entry point: builds the parts, sends the requests, runs the clock |
| `kernel` | simulated time and events: `Simulation`, `Routine`, `Resource`, `Store` |
| `runtime` | what parts share: `Request`, `Outcome`, `Calls`, `WorkerPool`, `Cores`, `NodeMetrics`, `RuntimeComponent` |
| `components` | one package per kind of part: `client`, `loadbalancer`, `service`, `cache`, `database`, `queue`, `external`, `kubernetes` |
| `random` | named random streams derived from the seed |
| `metrics` | counters, gauges and histograms on the run's timeline |
| `simulation` | run limits, and the steady-state test behind sampled mode |
| `reporting` | `ReportWriter`: the report and its digests |

After a run:

| Package | What |
| --- | --- |
| `report` | a stored report read back into records |
| `findings` | `RunAnalysis`: each part's status, root causes and symptoms |
| `explain` | the formulas behind each number |
| `slo` | objectives checked against a run |
| `sweep` | load sweeps and the knee |
| `seeds` | ranges across a seed group |
| `compare` | `RunComparer` and `InputDiff` |
| `check` | `archsim check`, the CI check |

Files in and out:

| Package | What |
| --- | --- |
| `export`, `imports`, `roundtrip` | docker-compose, Kubernetes, Terraform and Mermaid |
| `calibration` | inputs from Prometheus or OpenTelemetry, and the replay that checks them |
| `assumptions` | the page behind [`docs/assumptions.md`](../docs/assumptions.md) |
| `files`, `yaml` | reading and writing the files a caller names |

Shared: `queueing` (Erlang C, Zipf), `numeric` and `text` (arithmetic and number text as Python
does them), `settings` (a part's settings read leniently), `version`.

## Tests

```bash
./gradlew :archsim-engine:test                                # all but the measured runs
./gradlew :archsim-engine:test --tests '*SimulationCasesTests' # one class
./gradlew :archsim-engine:generate                            # rewrite the generated files
./gradlew :archsim-engine:parity                              # simulator vs recorded baselines (hours)
./gradlew :archsim-engine:speed                               # time every template
```

- **Against the recorded Python engine.** `GoldenParityTests` replays every recorded function
  call in `parity/golden`. `SimulationCasesTests` simulates small designs that each reach one
  feature (`simulator/cases.json.gz`), and `GoldenRunsTests` the 50 template runs. Reports are
  compared by `ReportComparison`, in the test fixtures that `archsim-cli` and `archsim-mcp` share.
  When one of these fails after an intended change, see
  [When a parity test fails](../docs/development.md#when-a-parity-test-fails).
- **Against theory and references.** `QueueingTheoryTests` (M/M/c, Erlang C, Little's law),
  `EstimateAgreementTests` (instant estimate against simulation), `StarterReferenceTests` and
  `SizingAuditTests`.
- **Generated files.** `GeneratedFileTests` fails when a committed file differs from what
  `generate` writes: the web app's engine fixtures, its landing-page run and
  `docs/assumptions.md`. Run `generate` and commit the result.
- **Measured runs.** `parity` and `speed` are tagged and left out of `test`.
  `-Parchsim.parity.only=queueing-lab` limits `parity` to some templates, and
  `-Parchsim.speed.out=benchmarks/perf/java-port.json` writes the file that
  [performance](../docs/performance.md) quotes.
- The other tests specify one class each.
