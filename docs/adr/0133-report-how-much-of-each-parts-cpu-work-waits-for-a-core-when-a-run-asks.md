---
status: proposed
date: 2026-12-04
decision-makers: Majid Abarghooei (owner)
---

# 0133. Report how much of each part's CPU work waits for a core, when a run asks

## Context and Problem Statement

P5d of the accuracy programme ([docs/accuracy-program.md](../accuracy-program.md)) measured how
long each container's threads wait for a CPU, in total, per request (ADR-0132). By P5d's rules,
fixed before its checks ran, P5e first holds that wait against the model's own CPU wait per
request at the same busy cores, whatever the verdict.

The model cannot give that figure today. A part's CPU work runs on `floor(cores)` executors, and
where its handlers outnumber them it queues for a free one, first come, first served (`Cores`).
Nothing records that wait:
- `cpuCoreUtilization` is the share of the executors busy;
- `meanQueue` and `meanQueueWaitMs` are the handlers' queue, a request waiting for a slot.

## Decision Drivers

- The comparison needs the model's total CPU wait per request, as the measured figure is the
  threads' total wait over the window divided by the requests served.
- What a simulation means must not change: the same document and seed give the same figures.
- A report's `resultDigest` stays the digest of its own result, as ADR-0050 defines it: of its
  summary, time series, parts, links and window.
- The parity tests stay as strong as they are. A run's report and its result digest are held to
  the frozen 0.16.0 engine's word for word, in the engine's tests and in the CLI's, the MCP
  server's and the calibrations' recorded replays. Those replays see only the text a command
  prints, a digest included.
- The figure is the same for every part with a CPU size: services, databases and caches.

## Considered Options

1. A figure in every sized part's summary (`meanCpuQueue`), report 1.22 and engine 1.6.5, with the
   comparisons reading it out.
2. The same figure in the summaries, written only when the run asks for it, after the report's
   result digest is taken.
3. A top-level section, only when the run asks for it (`cpuQueues`, by part).
4. A mean wait per piece of work (`meanCpuWaitMs`), from each piece's wait.
5. A trace span for the wait.

## Decision Outcome

Chosen option: 3.
- `Cores` counts, in a gauge of its part's over all its instances, each piece of work that finds
  no executor free, from when it asks for one until it gets one. Work that gets one at once is
  not counted.
- Services, databases and caches with a CPU size build that gauge as they build their busy one,
  and expose it (`RuntimeComponent.cpuQueue()`).
- A whole run asked with `RunRequest.withCpuQueues()` gets a top-level `cpuQueues`, written by
  `CpuQueues`. It holds, for each part with a CPU size, by its id, the gauge's mean over the
  window, rounded to 4 decimals, 0 where nothing waits.
- The section is outside the parts the result digest covers, so ADR-0050's definition is kept. A
  report that asks keeps the digest of its own result, which is also the digest of a run that
  does not ask.
- By Little's law, a part's CPU queue divided by the rate of requests the stack serves is the CPU
  wait each request spent at that part. That wait is summed over the part's instances, its
  operations or commands, and a database's replica applies. It is the same total over the
  requests that the measured figure is, without counting the pieces of work.

Option 1 was built first. It failed 65 tests outside the engine's own:
- the CLI's and the MCP server's recorded replays of `check` and `calibrate`, whose printed digests
  now differ;
- the benchmarks' snapshots of the Java port's steps, whose resources now held the figure;
- the pages that name the engine's version.

The engine's own comparisons could read the figure out and take the digest over what was left. The
CLI's and the MCP server's could not, short of masking their digests, which would weaken them for
every design with a sized part.

Option 2 was built next. It left the digest's value as an unasked run's, but a report that asked
then carried a digest that was not of its own result, since the figure sat inside the parts the
digest covers.

Option 4 needs the count of pieces per request, which differs by kind: one burst per service
request, one per database operation, one per cache command. Option 5 covers only the requests a run
samples.

### Consequences

- Good: no report a user or a test asks for changes, its digest included, so no version moves: the
  engine stays 1.6.4 and the report 1.21.
- Good: a report that asks is consistent: its digest is of its result, and its figures are an
  unasked run's.
- Good: the benchmark harness can ask for the section and set it beside each part's busy cores,
  which is what P5e-b compares.
- Bad: only a whole run's report has it. A quick check answered from a sample rebuilds its request
  and does not.
- Neutral: the web app, the API, the CLI and the MCP server do not ask, so they show nothing new. A
  later change can expose it to users.

### Confirmation

- `CoresTests`: the gauge counts work beyond the executors while it waits, and counts none, not
  even for an instant, where an executor is free for each piece.
- `CpuQueuesTests`: a part's mean over the window, to 4 decimals.
- `CpuQueueTests`:
  - a service on one core, 80% busy with constant 10 ms bursts arriving at random, holds M/D/1's
    1.6 waiting, within four standard deviations of ten-minute runs across twelve seeds (mean
    1.599, standard deviation 0.046);
  - a database on one core, half busy with constant 5 ms reads, holds M/D/1's 0.25 the same way
    (mean 0.2502, standard deviation 0.0042);
  - a cache with more threads than cores queues its commands;
  - a part without a CPU size is left out, and a run that does not ask has no `cpuQueues`;
  - asking leaves the parts' figures and the result digest as they are, and the digest is the
    report's own.
- `RunRequestTests`: asking changes nothing else in the request, and the other changes keep it.

## More Information

- ADR-0132 records the measured side; P5d's rules and results are in
  [docs/accuracy-program.md](../accuracy-program.md).
- [docs/simulation-model.md](../simulation-model.md) documents the section.
