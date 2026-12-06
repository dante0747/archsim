# Engine internals

How a simulation runs in code, for anyone changing the simulator. What is modelled, and why, is in
the [simulation model](simulation-model.md); the engine's packages are listed in
[archsim-engine's README](../archsim-engine/README.md).

## A run, step by step

```
Simulator.run(design, RunRequest)
├─ RunPreparer.prepare      resolve the scenario, size the parts, validate, count the requests
├─ RunSimulation.simulate
│  ├─ Assembly.build        the host machine, the links (EdgeRuntime), then each part (Parts)
│  ├─ Arrivals.start        client groups send the workload's requests
│  └─ run in 200 chunks     progress, cancel and budgets checked between chunks
└─ ReportWriter.write       figures, findings, cost, confidence, provenance and digests
```

`Simulator` keeps nothing between runs, so one instance serves every thread; each run is
single-threaded. In sampled mode (`SimulationMode.SAMPLED`) the simulator runs the warm-up and a
steady sample first, and answers from the sample if `Stationarity` finds it steady; otherwise it
runs the whole design and says why.

Try it in a test:

```java
Simulator simulator = new Simulator(StandardComponents.registry(), PriceSnapshots.shipped());
ObjectNode report = simulator.run(design, RunRequest.of(null));   // null: the design as drawn
```

## The kernel

`kernel.Simulation` holds the clock, in milliseconds, and a queue of events. It processes them one
at a time, ordered by time, then priority, then the order they were scheduled in. That is SimPy
4.1.2's order, kept so the engine reproduces the runs the Python engine recorded
([ADR-0048](adr/0048-keep-simpys-order-of-events.md)). The kernel depends on nothing else in the
engine.

| Call | What it gives |
| --- | --- |
| `after(delay, next)` | runs `next` once `delay` ms have passed |
| `timeout(delay)` | an event that happens after `delay` ms |
| `event()`, `promise()` | an event someone else triggers, with or without a value |
| `start(body)` | a `Routine`: a process made of steps |
| `anyOf(...)`, `allOf(...)` | a `Condition` over several events |
| `Resource`, `Store` | slots and queues, as SimPy has them |

There are no coroutines and no threads inside a run. Code is written as steps: a step does its
work, then schedules the next step for when an event happens. `Steps` runs a chain of steps that
finish at once in a loop, so a long chain needs no deeper stack
([ADR-0114](adr/0114-take-a-run-of-steps-that-finish-at-once-in-a-loop-not-on-the-stack.md)).

## Parts

Each part of a design is a `runtime.RuntimeComponent`, built from its validated config by
`simulator.Parts`. The one method every part implements:

```java
public abstract void handle(Request request, Consumer<Outcome> done);
```

A part does its work through the kernel and calls `done` exactly once with the request's
`Outcome`. `ExternalApiRuntime` is the shortest example:

```java
public void handle(Request request, Consumer<Outcome> done) {
    double start = now();
    metrics().arrive(start);
    if (this.rateLimit != null && !this.rateLimit.tryTake(start, 1.0)) {
        done.accept(fail(request, FailureReason.RATE_LIMITED, RATE_LIMITED));
        return;
    }
    ...
    double took = sampleTime(this.latency, this.latencyStream);
    simulation().after(took, () -> answer(request, start, took, done));
}
```

A part calls the parts after it through `runtime.Calls`, which adds the link's latency each way,
applies a planned outage, and gives up at the caller's timeout while the callee keeps working.
`WorkerPool` (slots with a bounded queue) and `Cores` (CPU executors, contention and a CPU ceiling)
are the building blocks most parts share. One package per kind of part is under `components`.

Every request ends in exactly one outcome. `NodeMetrics` counts arrivals, completions, rejections
and failures downstream, and the tests check that they add up.

## Randomness

`random.RandomStreams` gives each named stream its own generator, seeded from the run's seed and
the name, so adding a stream does not shift any other. Name a stream after what it draws for, and
take it from the context when the part is built:

```java
this.latencyStream = context.stream("node:" + node.id() + ":latency");
```

The generator is Python's Mersenne Twister, step for step
([ADR-0047](adr/0047-draw-python-random-streams-in-java.md)), and the simulator takes
transcendental functions from `StrictMath`. Together they make a report the same on every
platform. Drawing one more number from an existing stream shifts every later draw from it, so it
changes results and needs an engine version bump.

## The report

`reporting.ReportWriter` turns the finished run into JSON: the window, what clients experienced,
time series, each part and link, findings, traces, cost, confidence and provenance. A part adds
its own figures through `extraSummary()` and its own series through `extraTimeseries()`.

`provenance.resultDigest` is a SHA-256 over the summary, time series, parts, links and window.
Adding a figure to any of them changes every digest, so a new figure needs:

1. the measurement in the part, and its value in `extraSummary()` or `extraTimeseries()`;
2. an engine version bump and a parity departure
   ([when a parity test fails](development.md#when-a-parity-test-fails));
3. its definition in the [simulation model](simulation-model.md#measurement-window-and-metric-definitions);
4. the web app's types (`apps/web/src/lib/types.ts`), if it shows the figure.

A figure only some callers need can stay outside the digest, behind a `RunRequest` flag, as the
parts' CPU queues do
([ADR-0133](adr/0133-report-how-much-of-each-parts-cpu-work-waits-for-a-core-when-a-run-asks.md)).

## Debugging a run

- `archsim run design.json --out report.json` writes the whole report. Each part's entry in
  `nodes` has its figures and, under `explain`, the formulas behind them filled in with the run's
  numbers.
- `traces` holds about 1,200 sampled requests, span by span: every hop, wait, lock and retry.
- Shorten the workload (`durationS`, `warmupS`) and drop the load until the behaviour you are
  chasing still shows; a run of a few seconds is quick to step through in a debugger.
- The same design, scenario and seed always give the same `resultDigest`. If two runs differ,
  something reads state outside the run: a static field, the wall clock, or an iteration order
  that depends on object identity.
