---
status: proposed
date: 2026-12-03
decision-makers: Majid Abarghooei (owner)
---

# 0127. Record where a request's time goes in every measured repeat

## Context and Problem Statement

The bottleneck check ([ADR-0126](0126-judge-a-model-by-how-it-reaches-its-knee.md)) found five of
the 14 latest runs reaching their knee with the stack's busiest container at 56% to 84% of its
CPUs (java-mixed, go-mixed, chain, pg-mixed, python-wide). At that load a CPU queue alone gives
a p95 of a few milliseconds, not the objective's 50: something else sets the tail. The model has
none of it, and its knee is CPU saturation.

Each measured repeat recorded k6's latency and each container's busy cores, and nothing that
could say where a request's time went. It did not record the time a request waited in k6 before
it was sent, or the time the service's tasks, or k6's, waited for a CPU. It fetched the service's
`/stats`, with its per-request timings and garbage-collection pauses, and dropped them from
`measured.json` (calibration passes have always kept them whole).

The accuracy programme ([docs/accuracy-program.md](../accuracy-program.md), P3) names five
hypotheses: runtime pauses (H1), run-queue delay inside the VM (H2), contention before the
handler (H3), the load generator (H4), and the testbed (Windows' scheduling of the VM's CPUs, the
VM's bridge network) with the service's HTTP stack (H5). Each needs a measurement
that can refute it. What should the harness measure, where, and how does it keep the
measurement from changing what it measures?

## Decision Drivers

- Each hypothesis has a measurement that can refute it.
- The runs the model is judged on carry the evidence, including the third held-out set, which is
  measured once and never again ([ADR-0090](0090-register-a-second-held-out-set-before-the-next-model-change.md)).
- No committed figure, aggregation or file changes, and every older file still reads.
- Little added work in k6 and in the containers during the measured window. k6's own overhead
  has moved the tail before: its collector marking idle virtual users' memory
  ([ADR-0086](0086-keep-the-load-open-loop-past-the-objective-and-close-in-on-the-measured-knee.md)).
- It works on the laptop's Docker Desktop VM and on Linux hosts, and on kernels without pressure
  stall information.

## Considered Options

- (a) Record the instruments in every measured repeat and calibration pass, plus a `tail-check`
  command that measures a stack at shares of its knee and runs an echo ladder.
- (b) Record them only in `tail-check`, behind a switch; campaigns unchanged.
- (c) Per-request traces: k6's output of every request, and the service logging each request's
  times.
- (d) Profile the scheduler in Docker's VM (`perf sched`, eBPF's run-queue latency).

For the run-queue delay: cgroup v2's pressure stall information (`cpu.pressure`); each thread's
`run_delay` in `/proc/<pid>/task/*/schedstat`; or `cpu.stat`'s throttling counters. For the
no-work baseline: the service's own `/health`; or a separate echo container on the service's
CPUs.

## Decision Outcome

Chosen option: (a) for the pressure shares and the service's figures, with pressure stall
information and `/health`, because it puts the evidence in the runs the model is judged on for
the cost of a file or two per reading. For k6's breakdown, since 3 Dec 2026, (b): `tail-check`
alone asks for it, behind a switch, after it failed the perturbation check below.

Every measured repeat in `measured.json` records:
- `k6CpuWaitShare`: the share of the middle of the window in which at least one of k6's tasks
  waited for a CPU, read with k6's CPU time in the same `cat`;
- each container's `cpuWaitShare` and `cpuStallShare` in `resources`: the share of the window in
  which at least one of its tasks waited for a CPU, and in which all of its non-idle tasks did;
- `server`: the service's timings (the handler, its own share, each dependency call) by count,
  median, p95 and p99, and its collections and pause time. Both count from the repeat's reset,
  before k6's warm-up, so they span the warm-up as well.

Calibration passes record the containers' shares in `calibration.json`. A kernel without pressure
stall information gives no shares.

`tail-check <experiment>` measures an experiment's stack at shares of its latest measured knee as a
campaign measures a step, then the echo ladder: k6 against `/health`, which does no work, at the
same loads. It also asks k6 for its breakdown of a request's time, from always-passing thresholds on
tagged sub-metrics in `load.js` (`BREAKDOWN=1`): `waitingP95` and `waitingP99` (the response's wait:
the server, the network and k6's own delay in reading it), `blockedP95` and `connectingP95` (k6
before sending). `--no-breakdown` leaves it out, as a campaign does, and the file says which
(`breakdown`). The model inputs keep their shape either way: the low-load reference copies k6's
figures without the breakdown (`K6Measured.withoutBreakdown`). It writes `results/investigations/`
and refuses, before Docker starts, a held-out experiment with no comparison: it stays sealed until
its campaign, on a frozen engine, has measured it.

### Consequences

- Good, because each of H1 to H5 has a measurement that can refute it. The third held-out set
  records the pressure shares and the service's figures at no extra Docker time; k6's breakdown,
  and with it H3's W − H − E and H4's blocked time, comes from `tail-check` alone.
- Good, because `StepAggregation` and `RepeatResources` are unchanged: every committed comparison
  stays byte for byte as it was, and re-derived model inputs are byte-identical.
- Bad, because as first decided every k6 run kept three more tagged sub-metrics, and every
  reading of a container reads one more file, at a cost to what is measured that was not yet
  measured. A perturbation check had to pass before any evidence from these figures was used:
  k6's busy cores at the highest loads within 10% of the committed runs' at the same loads. If it
  failed, the thresholds would come out of `load.js` until a cheaper way was found, and the runs
  measured meanwhile would say so.
- **Applied on 3 Dec 2026.** The check failed in P3's experiments: k6's busy cores were more than
  10% off the committed runs' at 8 of the 24 steps it reached, pg-mixed's knee among them, and
  k6's CPU per request was a median 8% higher where the services' was 3%. So the thresholds left
  the campaigns' k6 runs and their calibration passes: only `tail-check`, an investigation whose
  file names its cost, still asks for them. They come back to the campaigns only if a
  head-to-head measurement (the same stack, the same day, with and without them) shows their
  cost within the budget. P3's five investigation files were measured with them, and say so.
- Bad, because pressure stall information is measured inside Docker's VM: it sees the VM's
  scheduler, not Windows' scheduling of the VM's CPUs.
- Neutral, because p95s do not subtract: the time outside the handler (k6's wait less the
  handler's) is an inference, not a reading, and the echo ladder's floor includes the service's
  HTTP stack.

### Confirmation

- Tests: `K6MeasuredTests` (the breakdown and its guards), `K6Tests` (the campaigns' k6 command as
  it was before the breakdown, which is sent only when asked), `CgroupReadingTests` and
  `CgroupsTests` (pressure, and kernels without it on both paths), `WindowResourcesTests`,
  `K6CpuTests`, `ServerFiguresTests`, `MeasurementTests` (a repeat's fields in order),
  `ServiceInputsTests` and `RecordedPartsTests` (the model inputs' shape), `TailCheckTests` and
  `TailCheckCommandTests` (an investigation's every k6 run asks for the breakdown, and
  `--no-breakdown` none).
- The perturbation check ran on 3 Dec 2026, in P3's second pull request. It failed, and its
  consequence is applied (above).

## Pros and Cons of the Options

### (b) Only in `tail-check`

- Good, because the campaigns stay exactly as they were, with no perturbation risk.
- Bad, because the runs the model is judged on, the third held-out set among them, would not
  show what set their tail, and a held-out set cannot be measured again.
- Bad, because a repeat would have two code paths, one of them used only in investigations.

### (c) Per-request traces

- Good, because each request's time is attributed exactly, not inferred from percentiles.
- Bad, because k6 writing every request at 5,000 req/s costs it far more than three sub-metrics,
  and the service logging each request changes the CPU per request the calibration measures.
- Bad, because each repeat's files grow by hundreds of thousands of lines.

### (d) Profiling the VM's scheduler

- Good, because it gives the scheduler's own view, thread by thread.
- Bad, because it needs privileged tools inside Docker Desktop's VM that contributors and CI
  runners do not have, and its cost during the window is larger and harder to bound.

### The run-queue measure

- Per-thread `schedstat` is exact for each thread, but a reading would list every thread of every
  container (dozens in the JVM), at many times the cost of one file per container.
- `cpu.stat`'s throttling counters measure CPU quotas. The stacks are pinned with cpusets, not
  quotas, so they would read zero.

### The no-work baseline

- A separate echo container would measure the testbed alone. But it would be another process with
  another HTTP stack, one more container on the stacks' CPUs, and not the path the service's
  requests take. `/health` is that path without the handler's work.

## More Information

- The programme's tracker, P3: [docs/accuracy-program.md](../accuracy-program.md).
- What k6's own CPU already records (`k6Cores`):
  [ADR-0086](0086-keep-the-load-open-loop-past-the-objective-and-close-in-on-the-measured-knee.md).
- The checks this evidence feeds: [ADR-0125](0125-check-the-model-against-its-own-calibration.md),
  [ADR-0126](0126-judge-a-model-by-how-it-reaches-its-knee.md).
