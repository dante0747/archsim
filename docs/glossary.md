# Glossary

Terms the code and the docs use without explaining them each time.

## Designs and runs

**Design**, **document**: one versioned JSON file holding the architecture, the workload, the
scenarios and the layout ([schema](schema.md)).

**Part**, **node**: one box in a design (a service, a database, a cache...). The UI says part; the
JSON and the code say node.

**Link**, **edge**: a call from one part to another, with its latency, timeout and retries.

**Template**: a ready-made design in `examples/`, offered in the templates gallery.

**Scenario**: a named set of overrides applied on top of a design, to compare alternatives.

**Objectives**: the latency and availability targets a run is judged against (SLOs).

**Seed**: the number every random stream of a run is derived from. Same design, scenario, seed and
engine version: same result. A **seed group** runs one scenario at several seeds to show the spread.

**Digest**: a SHA-256 in every report. The input digest covers what was simulated, the result
digest the results. Equal result digests prove a run was reproduced.

**Engine version** and **ArchSim version**: two numbers. The engine's (`EngineVersions.ENGINE`)
changes only when the same design and seed could give a different result; ArchSim's
(`gradle.properties`) changes with each release
([two version numbers](getting-started.md#two-version-numbers)).

## What ArchSim works out

**Instant estimate**: what queueing formulas predict for a design at its peak, without simulating.

**Design review**: rules run over a design before it is simulated: single points of failure,
missing timeouts, stacked retries and more.

**Sampled mode**, **quick check**: answering a long steady run from its warm-up and a steady
sample instead of simulating all of it. Opt-in.

**Knee**, **breaking point**: the highest load that still meets the objectives, found by a load
sweep. **Saturation** is where the design stops keeping up, at the throughput it plateaus at.

**Sweep**: a design run at a series of constant loads to find its knee.

**Provenance** of an input: whether it was measured, documented, assumed or illustrative. An
**illustrative** number is a placeholder to replace ([assumptions](assumptions.md)).

**Technology tier**: **core** technologies are the ones ArchSim focuses on and validates first;
every other is **experimental**. The tier is a label and never changes a result.

**Calibration**: setting a design's inputs from Prometheus metrics or OpenTelemetry traces, then
replaying the observed traffic to check the fit ([calibration](calibration.md)).

## Running a server

**Workspace**: where projects and runs belong, personal or a team's, with viewer, editor and owner
roles. Without sign-in everything is in the `default` workspace.

**Sandbox**: a workspace a visitor gets without signing in, with small limits, deleted with
everything in it after 24 hours.

**Worker**: a process (`archsim-app worker`) that simulates the runs the API queues.

**Lease**: a worker's claim on a run, renewed every heartbeat. A run whose lease runs out is
requeued, and failed the second time.

## Accuracy

**Experiment**: a small real stack (a service, PostgreSQL, Redis, Kafka...) that the benchmarks
calibrate at low load, predict, then measure with k6 ([accuracy report](validation.md)).

**Held-out experiment**: one registered and sealed before it is measured, predicted by a frozen
engine, and never used to tune the model. **Tuned-on** experiments are the ones the model was
developed against.

**Frozen engine**: an engine version tagged before a held-out campaign, so the predictions come
from code that never saw the measurements.

**Kept run**: a recorded run of an experiment in `benchmarks/results/`, used for in-sample
development checks (`resimulate`).

**Criteria 1, 2, 3a, 3b**: the thresholds a technology must meet to count as validated, proposed
in [the accuracy report](validation.md#proposed-tier-thresholds). 3b needs a second machine.

## The code's history

**Python engine 0.16.0**, **frozen engine** (in parity tests): the original engine, in Python. The
Java port replaced it and its last version was kept as the reference
([parity](../parity/README.md)).

**Golden files**, **recorded cases**: what the Python engine gave for recorded inputs, in
`parity/` and the modules' test resources. Never recorded again.

**Parity test**: a test that holds the Java code to the golden files and recorded cases.

**Departure**: a deliberate difference from the recorded Python output, written as code that
reads the recording as the change would have written it
([when a parity test fails](development.md#when-a-parity-test-fails)).

**Stage 1 to 7**: the stages of the [Java port](proposals/java-25-port.md), from the design model
(stage 1) to the benchmark harness (stage 7).

**W21 to W29**: numbered work items of the accuracy rounds of October and November 2026. A trial
or ADR that names one says what it was.

**P1 to P10, H3, S1 to S5**: the steps of the [accuracy programme](accuracy-program.md): its
recommendations, the third held-out set and smaller findings.
