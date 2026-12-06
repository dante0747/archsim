# Developing ArchSim

How the repository is laid out, how it is tested, and what to do when a test that holds the engine
to recorded data fails. Setting up and the checks to run before a pull request are in
[CONTRIBUTING.md](../CONTRIBUTING.md); how the parts fit together is in
[architecture](architecture.md), and how a simulation runs in code in
[engine internals](engine-internals.md).

## Repository layout

```
archsim-model/      Java: the design document's records, upgrades, JSON Schema and validation
archsim-engine/     Java: sizing, cost, review, the instant estimate, the simulator, and more
archsim-app/        Java: the HTTP API (Spring Boot), started as api, worker, migrate or seed
archsim-api-tests/  Java: black-box tests of the HTTP API
archsim-cli/        Java: the `archsim` command line
archsim-mcp/        Java: the MCP server for AI coding agents
archsim-benchmarks/ Java: the accuracy benchmarks' harness (its data is in benchmarks/)
archsim-tools/      Java: the commit message check, CI's changed parts, releases, price refresh
build-logic/        The Gradle build's shared conventions (with gradle/ and config/checkstyle/)
apps/web/           Next.js: the editor, results and dashboard, and the website archsim.io
examples/           The templates: example designs with scenarios
parity/             What the Python engine 0.16.0 recorded: the Java tests' reference data
benchmarks/         The accuracy benchmarks' stacks, k6 load and results
docs/               Documentation, the ADRs and the accuracy report
deploy/             The compose kit for a public server
```

Each module has a README: [archsim-model](../archsim-model/README.md),
[archsim-engine](../archsim-engine/README.md), [archsim-app](../archsim-app/README.md),
[archsim-api-tests](../archsim-api-tests/README.md), [archsim-cli](../archsim-cli/README.md),
[archsim-mcp](../archsim-mcp/README.md), [archsim-benchmarks](../archsim-benchmarks/README.md),
[archsim-tools](../archsim-tools/README.md), the [web app](../apps/web/README.md) and the
[parity data](../parity/README.md).

## Tests

| Kind | Where | Run |
| --- | --- | --- |
| Unit tests | each module's `src/test` | `./gradlew :archsim-engine:test` |
| One class or method | | `./gradlew :archsim-engine:test --tests 'SweepAnalysisTests'` |
| Parity with recorded data | model, engine, CLI, MCP | part of each module's `test` |
| Queueing theory | `archsim-engine`, `simulator` package | part of `test` |
| Database | `archsim-app`, on an embedded PostgreSQL | `./gradlew :archsim-app:test` |
| HTTP, black box | `archsim-api-tests` | `./gradlew :archsim-api-tests:apiTest -Parchsim.api.start=java` |
| Long measured runs | `archsim-engine`, `archsim-benchmarks` (tags `parity`, `speed`) | `./gradlew :archsim-engine:parity` |
| Web unit tests | `apps/web`, Vitest | `npm test`, or `npx vitest run src/lib/sweep.test.ts` |
| End to end | `apps/web/e2e`, Playwright | `npm run e2e` |
| Accuracy against real systems | `archsim-benchmarks`, with Docker | [Reproduce](validation.md#reproduce) |

`./gradlew build` runs every module's `test` but not the black-box, measured or end-to-end tests.

When you write tests:

- Write the test first ([Java conventions](java-conventions.md#tests)). Test classes end in
  `Tests`, and each test is named `method_state_result`.
- Don't depend on wall-clock speed beyond generous limits, and keep simulated durations short.
- A test that reads a file outside its module names it in the module's
  `readsFromTheRepository(...)`, so Gradle reruns the test when the file changes
  ([ADR-0123](adr/0123-make-the-repository-files-that-tests-read-their-inputs.md)).

### Generated files

Some committed files are written by a command, and a test fails when they drift from it. Rerun the
command and commit what it writes:

| Files | Command |
| --- | --- |
| `apps/web/src/test/fixtures/*.json`, `apps/web/src/data/landing-run.json`, `docs/assumptions.md` | `./gradlew :archsim-engine:generate` |
| The generated blocks of `docs/validation.md`, `docs/validation/`, `accuracy.json` | `./gradlew :archsim-benchmarks:run --args="report --json --dev"` |
| `docs/validation/java-parity.md` | `./gradlew :archsim-benchmarks:run --args="java-parity"` |

## CI

CI runs only the jobs a change can affect, so a run takes no longer than the change needs:

- The `changes` job runs archsim-tools' `ChangedParts` on the files a change touches; its log says
  which file needs each job. The rules are in `Rules`. A path no rule names runs every job, and so
  do changes to CI itself, a push that rewrites history, and a run started by hand.
- A change to anything the website is built from, or one that deletes a file, runs the website's
  build, which fails on a broken link or anchor.
- When a test starts reading a file outside its module, list the file (`readsFromTheRepository`
  for Java, `apps/web/src/test/repository-reads.txt` for the web app) and give it a rule that runs
  the test's job. `RulesTests` checks the Java and Web jobs
  ([ADR-0124](adr/0124-hold-cis-change-rules-to-the-files-the-tests-read.md)).
- `CI result` passes when every job passed or was skipped as not needed. It is the one check to
  require on main ([ADR-0122](adr/0122-require-one-ci-result-and-a-green-run-before-a-release.md)).
- Pushes to main never cancel one another, and a later push does not rerun a job its change does
  not need: a failure stays in the run where it happened.
- The accuracy benchmarks (`.github/workflows/benchmark.yml`) run by hand only.
- Dependabot opens monthly groups of minor and patch updates; a major release gets a pull request
  of its own.

## When a parity test fails

ArchSim's engine was first written in Python. Before the Java port deleted it, the project recorded
what the Python engine 0.16.0 gave: every call of its functions in `parity/golden`, small
simulations and the template runs whole, and sessions of its CLI and MCP server. These recordings
are never recorded again. They are the reference that catches a change to results nobody meant to
make.

When one of these tests fails:

1. **Decide whether you meant it.** If you didn't, it is a bug: fix the code.
2. **If you did,** bump `EngineVersions.ENGINE` when results for the same design and seed change
   ([Changing simulation semantics](../CONTRIBUTING.md#changing-simulation-semantics)).
3. **Record a departure; never edit the recordings.** A departure reads the recorded output as
   your change would have written it, so everything else is still compared exactly:
   - A figure or text in a report: add a `*Departures` class to
     `archsim-engine/src/testFixtures/java/io/archsim/engine/parity/`, use it in
     `ReportComparison`, and test it in a `*DeparturesTests`. `KneeDepartures`
     ([ADR-0119](adr/0119-one-knee-the-highest-load-that-meets-the-objectives.md)) and
     `QueueHoldDepartures` ([ADR-0117](adr/0117-count-a-queues-holding-time-from-its-consumers-alone.md))
     are good models.
   - A whole run that moves (its requests arrive at other times, say): list the run, the parts of
     its report that move, and why, in
     `archsim-engine/src/test/resources/io/archsim/engine/simulator/departed-runs.json`. Those
     parts are checked by their digest instead, and the rest of the report is still compared.
   - The document schema, or the component catalog's text, which `archsim-model` checks: extend
     `SchemaDepartures`, in `archsim-model`'s test fixtures, as `RedeliveryDepartures` does for a
     queue's descriptions.
   - The CLI's or the MCP server's own output: read it through your departure in their replays
     (`Replays` in `archsim-cli`, `McpSessionTests` in `archsim-mcp`, as `KneeAnswers` does).
4. **Say in the pull request** which recorded outputs changed and why, and link the ADR if the
   change needed one.
