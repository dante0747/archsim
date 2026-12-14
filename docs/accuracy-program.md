# Accuracy improvement programme

The plan and the state of the programme that follows the simulation accuracy review of
2 Dec 2026. Each recommendation lands in a pull request of its own, and each pull request updates
this page, so that the programme can be resumed from it alone: what is done, what is next, what
each step must show, and what it found.

[docs/validation.md](validation.md) holds the evidence; this page holds the plan, the status and
the figures that judge each step. A finished step keeps its question, what was done, its criteria,
what it found and what later steps rely on. Their longer record, every working figure included,
is this page at `b0bb86f7`; each step's decision rules, word for word, are this page at the commit
that fixed them.

## Ground rules

- One recommendation, one branch, one pull request; a pull request merges only with CI green and
  the `java-reviewer` agent's approval (AGENTS.md), squashed onto `main` under the owner's name.
- No model change before the third held-out set is registered (as
  [ADR-0090](adr/0090-register-a-second-held-out-set-before-the-next-model-change.md) did for the
  second). Its measurements are never used to tune the model.
- A model change is judged in-sample on the kept runs (`resimulate`, development checks) by the
  criteria fixed before it (P2), and out of sample by the third held-out campaign once it is
  frozen. A knee in the right place with the wrong mechanism is not an improvement.
- No benchmark figure is claimed better unless the difference exceeds the run-to-run spread
  (about 9% on the knee between calibrations of the same stack, ADR-0095's refit).
- Paid infrastructure (P9's bare-metal machines) waits for the owner's approval.

## Baseline (2 Dec 2026, `main` 7a5c66b5; the latest runs predicted by engine 1.6.0)

| Measure | Held out (5 experiments) | Tuned on (9 experiments) |
| --- | --- | --- |
| Median absolute knee error, counted runs | 16.5% over 15 runs (bottleneck arithmetic 16.2%) | 11.8% over 26 runs |
| Worst knee error | -27.4% | -31% (pg-mixed, a calibration that ended early) |
| Measured knee inside the predicted 80% range | 12 of 15 | 25 of 26 |
| Criterion 2 (p95 within a factor of 2 or 3 ms at or below the knee) | 1 of 5 experiments (go-pool) | 0 of 9 |
| Criterion 3a (no unstable step at or below the knee) | 2 of 5 | 4 of 9 |
| Model consistent with its own calibration (P1) | 1 of 5 (go-pool) | 0 of 9 |
| Model's median above the stack's at the top pass, no client network (P1) | 4 of 5 | 9 of 9 |
| Busy cores within 25% or 0.1 cores at every step up to both knees (P2) | 3 of 5 | 3 of 9 |
| p95 within a factor of 2 or 3 ms at 0.5, 0.75 and 0.9 of each side's own knee (P2) | 1 of 5 | 2 of 9 |
| Bottleneck agreeing at each side's own knee (P2) | 4 of 5 | 4 of 9 |
| The three P2 checks over all counted runs: busy cores, shape, bottleneck | 8 of 15, 5 of 15, 11 of 15 | 43 of 80, 24 of 82, 36 of 79 |

kafka's latest run is disturbed: the rows of the latest runs show its checks as they are (each
fails), and the counted-run row leaves it out.

The P2 rows were added with P2's checks, on the same results. The simulator's own noise on a
knee, the spread of the predicted knee across its ten seeds, is 1.4% (median) and 2.0% (90th
percentile) over the 42 committed runs that record it: ADR-0126's floor for an in-sample change.
The engine's own speed, `./gradlew :archsim-engine:speed`'s, was recorded on 4 Dec 2026 before any
engine change (`benchmarks/perf/engine-1.6.4.json`): 25 templates, a median of 59,067 simulated
requests per second (26,000 to 300,000).

## Recommendations

| # | Recommendation | Depends on | Status | Branch | Pull request | Merged as |
| --- | --- | --- | --- | --- | --- | --- |
| P1 | Calibration residuals and consistency checks | - | merged | `feat/calibration-consistency-check` | [#54](https://github.com/dante0747/archsim/pull/54) | `677e6314` |
| P2 | Evaluation criteria beyond the knee: CPU per step, latency shape, bottleneck | P1 | merged | `feat/mechanism-checks`, `feat/judge-model-change` | [#56](https://github.com/dante0747/archsim/pull/56), [#57](https://github.com/dante0747/archsim/pull/57) | `e2f00d8f`, `6e629aa4` |
| P3 | Tail-latency mechanisms: instrumentation, experiments, evidence | P2 | merged | `feat/tail-instruments`, `docs/tail-rules`, `fix/tail-check-measured-held-out`, `fix/tail-check-service-image`, `docs/tail-evidence`, `feat/breakdown-in-investigations-only` | [#58](https://github.com/dante0747/archsim/pull/58), [#59](https://github.com/dante0747/archsim/pull/59), [#60](https://github.com/dante0747/archsim/pull/60), [#61](https://github.com/dante0747/archsim/pull/61), [#62](https://github.com/dante0747/archsim/pull/62), [#63](https://github.com/dante0747/archsim/pull/63) | `dbdf7a58`, `e2d5f567`, `b21b8e65`, `a1793535`, `a779dfd0`, `12edf520` |
| H3 | Third held-out set, registered and sealed | P3 | merged | `feat/bursty-arrivals`, `feat/register-third-held-out-set`, `chore/record-third-set-commit` | [#64](https://github.com/dante0747/archsim/pull/64), [#65](https://github.com/dante0747/archsim/pull/65), [#67](https://github.com/dante0747/archsim/pull/67) | `a223cb2a`, `1410bcab`, `028cafcb` |
| P4 | Host contention model fitted per part | H3, P3 | merged: evidence and decision (ADR-0130); the switch comes with P5 | `docs/p4-part-contention` | [#68](https://github.com/dante0747/archsim/pull/68) | `a1650542` |
| P5 | The tail mechanisms P3 finds, in the model | H3, P3, P4 | in progress: P5a to P5d merged (two instruments, ADR-0131 and ADR-0132, and P5b's and P5d's evidence); P5e-a, the model's own CPU queue (ADR-0133), merged; P5e-b's rules in review | `feat/postgres-time-per-repeat`, `docs/p5b-rules`, `docs/p5b-evidence`, `feat/thread-waits-per-repeat`, `docs/p5d-rules`, `docs/cpu-pressure-share`, `docs/p5d-evidence`, `feat/model-cpu-queue`, `feat/model-cpu-waits-comparison` | [#69](https://github.com/dante0747/archsim/pull/69), [#70](https://github.com/dante0747/archsim/pull/70), [#71](https://github.com/dante0747/archsim/pull/71), [#72](https://github.com/dante0747/archsim/pull/72), [#73](https://github.com/dante0747/archsim/pull/73), [#74](https://github.com/dante0747/archsim/pull/74), [#75](https://github.com/dante0747/archsim/pull/75), [#76](https://github.com/dante0747/archsim/pull/76), [#77](https://github.com/dante0747/archsim/pull/77) | `2421a2ac`, `6e89b4f1`, `5ac6d0fc`, `c5e16b4b`, `650bd617`, `1254e62e`, `4a9f3d74`, `b0bb86f7` |
| P6 | Critical-path CPU apart from background CPU | H3 | planned | - | - | - |
| P7 | Mechanistic wake-up overhead in place of the rate-indexed cost curve | H3 | planned | - | - | - |
| P8 | Client connection pools per caller replica, CPU in segments around calls | H3 | planned | - | - | - |
| P9 | Bare-metal Linux testbed | owner's approval for hardware | planned | - | - | - |
| P10 | Experiments where dynamics decide, and a reference application | P8, parallel fan-out | planned | - | - | - |
| S1-S5 | Smaller findings (see below) | P4-P7 | planned | - | - | - |

## P1: calibration residuals and consistency checks

**Question.** Does each model agree with the calibration it was derived from? The harness's
anchor sets the client's latency so that the model's median at the top calibration pass equals the
measured one, floored at zero, and records the gap it cannot close (`residualMs`), which nothing
read.

**Done** (#54, `677e6314`;
[ADR-0125](adr/0125-check-the-model-against-its-own-calibration.md), proposed).
`calibration-check` simulates every kept run's model at each calibration rate and writes
`calibration-check.json`: p50, p95, success and per-container busy cores against the passes'
medians, and four checks (objective met where the stack met it, room for the client network, p95
within criterion 2's tolerance, busy cores within 25% or 0.1 cores), each None where it cannot be
made. A campaign checks its model right after predicting and logs what it contradicts. #55
(`fba0bb3c`) stamped the 95 check files with the commit that computes them.

**Criteria**, all met: every calibration rate simulated (95 kept runs' staircases); p50, p95 and
busy-core residuals reported per rate; saturation at a rate the stack served flagged (python-wide,
through its CPU and median); `residualMs` acted on (the client-network check); regression tests of
inconsistent calibrations (`CalibrationCheckTests`); no prediction, input or recorded file changed.

**Found** ([validation.md](validation.md#the-model-against-its-own-calibration) has the figures):
only go-pool's model is consistent with its calibration. 13 of the 14 latest models are slower
than their stack at the top pass before any client network (+7% to +68%; python-wide's is
saturated there).

**Limits.** The check of a kept run runs on today's engine, not the one that predicted it. Runs
before protocol v6 have no CPU check; runs before v5 no file.

## P2: evaluation criteria beyond the knee

**Question.** The knee error and criterion 2 say where the model's latency bends, not why.
java-mixed's and go-mixed's predicted knees are within 2% of the measured ones while the model's
busiest container is at 99-100% of its CPUs at its knee and the stack's at 56-71%. A model change
that removed the host machine's inflation would read as a regression by every measure the page
had. How is a model change judged, by rules fixed before it?

**Done.**
- #56 (`e2f00d8f`): three checks of each run's comparison (`MechanismChecks`): every modelled
  container's busy cores within 25% or 0.1 cores at every step up to both knees; the p95 at 0.5,
  0.75 and 0.9 of each side's own knee within criterion 2's tolerance; and the bottleneck, the
  busiest container's share of its CPUs at each side's own knee, CPU-bound from 85%. The
  validation page shows each latest run's
  ([How the model reaches its knee](validation.md#how-the-model-reaches-its-knee)), and the
  [development page](validation/dev-checks.md) counts them for every engine label.
- #57 (`6e629aa4`): `judge`, which applies
  [ADR-0126](adr/0126-judge-a-model-by-how-it-reaches-its-knee.md)'s rules (proposed) to two
  engine labels: no knee regression beyond the seed noise (sign test), no mechanism regression and
  a real improvement of what the change targets (exact McNemar tests), and the third held-out set
  out of sample. Criterion 2 and the knee error are unchanged.

**Criteria**, all met: every modelled container's CPU compared at every step up to both knees;
latency compared at equal shares of each side's own knee; criterion 2, the knee error and their
history unchanged (`ReportParityTests`); the bottleneck judged (CPU only); objective acceptance
rules for a model change fixed before it (ADR-0126 rules 1-4, the noise floor measured from the
committed seeds); no prediction, tier or recorded file changed.

**Found.**
- On the latest runs (engine 1.6.0's predictions) five models reach their knee by the wrong
  mechanism: java-mixed, go-mixed, chain, pg-mixed and python-wide, the stack's busiest container
  at 56-84% of its CPUs, the model's at 99-100%. java-mixed's and go-mixed's knees are right in
  place and wrong in mechanism. The model's tail is too thin at 0.9 of each knee in 11 of 14
  latest runs, and its busy cores too high in 8 (the validation page has the figures).
- `judge`'s worked example, the host machine's refit (`1.6.0-law` to `1.6.0-law-host-refit`,
  ADR-0095), regresses by rule 2. On the 56 runs both labels count, the busy cores newly fail in
  15 runs and newly pass in 1 (McNemar p = 0.0003), and the shape newly fails in 4 (p = 0.06).
  The knee moves no further than chance (24 runs better, 26 worse, 6 within the noise; median
  absolute error 16.5% to 16.6%), and the bottleneck agrees in 10 more runs and 3 fewer
  (p = 0.046). The host model bought the bottleneck's agreement with the busy cores and gained no
  knee: the evidence P4 starts from.

**Limits.** The bottleneck check sees only CPU: a pool and a tail both read as "not CPU-bound"
and agree. It reads only the cpusets a run recorded (10 of the 109 kept runs recorded none, all
from before protocol v5) and leaves out the containers behind kafka's queue. 85% is a line, and a
stack near it can fall either side between runs.

## P3: tail-latency mechanisms

**Question.** In five of the 14 latest runs (P2) the stack reaches its knee with its busiest
container at 56% to 84% of its CPUs; a CPU queue alone at that load gives a p95 of a few
milliseconds, not the objective's 50. What sets the tail, which the model, whose knee is CPU
saturation, lacks?

**Hypotheses**, each with a measurement that can refute it:

| | Hypothesis | Measured by |
| --- | --- | --- |
| H1 | Garbage-collection or runtime pauses | the service's collections and pause time per repeat (`server.gc`) |
| H2 | Run-queue delay in the VM's scheduler | each container's CPU pressure: the share of time its tasks waited for a CPU, as the kernel averages it over the container's CPUs (`cpuWaitShare`, `cpuStallShare`; [what it measures](#what-cpuwaitshare-measures)) |
| H3 | Runtime or pool contention before the handler | the client's p95 against the service's own handler p95, its own share and each dependency's (`server.timings`, counted from the repeat's reset, so over k6's warm-up as well as its window) |
| H4 | The load generator | k6's time blocked or connecting before sending (`blockedP95`, `connectingP95`), its own busy cores (`k6Cores`) and the share of time its tasks waited for a CPU (`k6CpuWaitShare`) |
| H5 | The testbed (Windows' scheduling of the VM's CPUs, the VM's bridge network) and the service's HTTP stack | the echo ladder: k6 against the health endpoint, which does no work, at the same loads |

**Done.**
- #58 (`dbdf7a58`): the instruments in every campaign's repeat, and `tail-check`, which measures
  an experiment's stack at shares of its knee and runs the echo ladder
  ([ADR-0127](adr/0127-record-where-a-requests-time-goes-in-every-measured-repeat.md), proposed).
- #59 (`e2d5f567`): the decision rules below, merged at 07:53 UTC on 3 Dec 2026, before the first
  `tail-check` ran (07:56).
- #60 (`b21b8e65`) lets `tail-check` measure held-out experiments their campaign has measured;
  #61 (`a1793535`) records a check's own service image and cpusets.
- #62 (`a779dfd0`): one `tail-check` of each of java-mixed, go-mixed, chain, pg-mixed and
  python-wide, every file `dirty: false`: pg-mixed's at `e2d5f567`, the others at `b21b8e65`
  (`benchmarks/results/investigations/2026-12-03T*-tail.json`). Their environment block names
  Node.js's image whatever the experiment and records no cpusets (#61 fixes both for later
  files); the stacks ran their own services on the committed runs' cpusets.
- #63 (`12edf520`): k6's breakdown left the campaigns, kept for `tail-check` alone, since the
  perturbation check failed (below).

**The rules** (word for word: this page at `e2d5f567`). These are investigations: nothing is
tuned on them, and no model change is judged by them. A step's figures are the median of its three
repeats; the echo ladder runs once at each load. A hypothesis is supported or refuted for an
experiment when 0.9 of the knee and the knee agree; otherwise it reads as load-dependent, with
each point's verdict. At a step, P is k6's p95, W its `waitingP95`, B its `blockedP95`, E the echo
ladder's p95 at the same load, H the service's handler p95 (on chain, the gateway's), G the share
of the 25 s its collector paused, M Node's longest pause, Q the share of the window the service's
tasks waited for a CPU (on chain either service's supports H2, and both refute it), and Qk the
same for k6's tasks.

| | Supported when | Refuted when |
| --- | --- | --- |
| H1 pauses | G ≥ 0.05 (enough of the time for a p95 request to meet a pause), or M ≥ P / 2 | G < 0.01, and M < P / 5 where known |
| H2 run queue | Q ≥ 0.10, and higher than at half the knee | Q < 0.02 |
| H3 before the handler | W − H − E ≥ P / 2 | W − H − E ≤ P / 10 |
| H4 load generator | B ≥ P / 10, or Qk ≥ 0.05 | B < P / 50, Qk < 0.01, and k6 under 80% of its CPUs |
| H5 testbed and HTTP stack | E ≥ P / 2 | E ≤ P / 10 |

Anything else is inconclusive. When H ≥ P / 2 the tail is inside the handler, and the dependency
calls' p95s say which part holds it. p95s do not subtract: W − H − E serves for magnitudes, not
small differences. The perturbation check comes first: at each step the median of the repeats'
`k6Cores` within 10% of the committed run's at the same offered load; a step outside it is not
used for H4. k6 has four CPUs on java-mixed, go-mixed and pg-mixed, two on chain and python-wide.
The model takes each mechanism supported in at least one experiment, with the part of the knee's
p95 it accounts for: E / P for H5, (W − H − E) / P for H3, H / P inside the handler.

**Verdicts** (supported or refuted at both 0.9 of the knee and the knee; otherwise each point's):

| | H1 pauses | H2 run queue | H3 before the handler | H4 load generator | H5 testbed and HTTP stack |
| --- | --- | --- | --- | --- | --- |
| pg-mixed | 0.9 refuted, knee inconclusive | inconclusive | 0.9 inconclusive, knee refuted | not used (perturbation) | refuted |
| java-mixed | refuted | **supported** | **supported** | 0.9 not used, knee **supported** | refuted |
| go-mixed | refuted | **supported** | inconclusive | 0.9 inconclusive, knee **supported** | refuted |
| chain | 0.9 inconclusive, knee refuted | inconclusive | 0.9 refuted, knee **supported** | 0.9 not used, knee **supported** | refuted |
| python-wide | refuted | **supported** | 0.9 **supported**, knee refuted | **supported** | 0.9 inconclusive, knee **supported** |

**Found.**
- **The perturbation check failed** at 8 of the 24 steps it reached, pg-mixed's knee among them:
  k6's CPU per request was a median 8% above the committed runs', the services' 3%. So H4's
  evidence at those 8 steps is not used, and the breakdown left the campaigns (ADR-0127, #63).
- **The testbed moves between days.** Near the knee a few per cent of capacity moves the p95 by an
  order of magnitude, and it does so between repeats of one step (java-mixed at 0.9 of its knee:
  25 to 493 ms). Against the committed runs of 23 Nov, pg-mixed's service needed 15% to 18% more
  CPU per request above 0.75 of the knee (PostgreSQL 22% to 29%), so its knee that day lay between
  3,700 and 4,440 req/s, within the 2,875 to 4,934 its kept runs have measured. java-mixed and
  go-mixed needed the same CPU per request, yet their p95 at 0.9 of the knee was 159 and 37 ms
  against 7.3 and 7.9: waiting, not work.
- **H2, the run queue** (java-mixed, go-mixed, python-wide): at the knee the service's tasks wait
  for a CPU 50%, 26% and 53% of the window, with its busy cores at 72%, 57% and 78% of its CPUs
  (8%, 9% and 13% at half the knee). On the single-CPU Node.js services (pg-mixed, chain) they
  wait 2% to 4% at every load.
- **H3, before the handler** (java-mixed at both loads, chain at its knee, python-wide at 0.9):
  55% of java-mixed's p95 at the knee (70% at 0.9), 64% of chain's, 50% of python-wide's at 0.9;
  go-mixed's 49% falls just short of the half the rule asks. Inside java-mixed's handler its
  database calls hold 17 to 50 ms at the p95, which suggests the requests wait first for a thread
  or a connection those calls keep; the pools' waits are not recorded, so that is an inference.
- **H4, the load generator** (python-wide at both loads; java-mixed, go-mixed and chain at the
  knee): k6's tasks wait for a CPU 6% to 8% of the window, and 19% to 22% on python-wide, where
  k6 is also blocked before sending (its p95 5 ms of 19 at 0.9, 15 ms of 81 at the knee).
- **H5, the testbed and HTTP stack** (python-wide at its knee): 94% of the p95, the echo's.
  gunicorn's sync workers take a new connection for every request: k6's time connecting reaches
  106 ms (p95) in the echo ladder.
- **Inside the handler** (pg-mixed): 94% of the p95 at the knee (84% at 0.9), in the PostgreSQL
  calls (their p95 60 and 285 ms; the handler's own work 0.01 ms), with the service's one CPU at
  87% and 99%. One repeat in three at half the knee and at 0.75 has a stall in those calls with
  nothing full. The repeats record no PostgreSQL-side time, so a stall in PostgreSQL cannot be
  told from a wait for a connection or for the event loop.
- **H1, pauses**: supported nowhere (at most 1.4% of the time; Node.js's longest 8 to 15 ms).

**What P5 takes from it.**
- **Waiting ahead of the handler grows with load well before the CPUs fill** (H2 and H3
  together): for a CPU, a thread or a connection. A CPU queue alone at that load waits about a
  request's CPU time on average (some 0.3 ms on java-mixed at its knee, an estimate for two CPUs at
  72% busy); the stacks wait tens of milliseconds. P5 models the threads and pools a request waits
  for before its handler runs, and the CPU's run queue as their threads see it.
- **A server that takes a connection per request** (python-wide's gunicorn sync workers) pays its
  setup in every request: a cost the design can name.
- **pg-mixed's tail is in its database calls.** PostgreSQL's own time per repeat is recorded first
  (P5a).
- **Not for the model:** the load generator's own delay (H4) is the testbed's. On python-wide it
  is large enough (k6 waiting 22% of the time, its sends held 15 ms at the p95) to ask how much of
  its measured knee is the stack's. That is P9's case; until then python-wide's knee is read with
  it.
- **For every check:** a comparison at fixed shares of a knee measured on another day lands in
  another regime when the knee has moved, and near a knee the p95 varies by an order of magnitude
  between repeats. A model change is judged on runs paired within a campaign (ADR-0126), never
  across days.

**Acceptance criteria.**

| Criterion | Status |
| --- | --- |
| Each hypothesis has a measurement that can refute it | met by the instruments above |
| The instruments change no committed figure and every older file still reads | met: new fields only in the repeats and calibration passes measured from now on |
| The instruments do not perturb what they measure | not met: the check failed at 8 of the 24 steps; applied: the breakdown left the campaigns (ADR-0127, #63) |
| Decision rules fixed before the experiments | met: #59 merged before the first `tail-check` ran, and not changed after |
| Experiments on the stacks whose knee is not CPU's, with evidence per hypothesis | met: five `tail-check`s |
| Conclusions name the mechanisms P5 models, with the share of the knee's p95 each explains | met, with the instrument P5 needs first (PostgreSQL's own time) |

## H3: a third held-out set

**Question (the review, high priority).** Both held-out sets are spent for the next model
changes: P2 and P3 read their results, and P4 to P8 change the model with them in view. Without
experiments registered before those changes, their accuracy could be shown only in sample.

**Done**, by the second set's method (ADR-0090): each experiment tests one claim, what would count
against the model is written down before it is measured, it differs from an experiment already
measured only in what it tests, and it runs on services that exist.
- #64 (`a223cb2a`): a step loaded in bursts at its mean rate, and the same bursts simulated
  ([ADR-0128](adr/0128-load-a-step-in-bursts-at-its-mean-rate-and-simulate-the-same-bursts.md)).
- #65 (`1410bcab`): java-small-heap, java-narrow, go-pool-6, pg-read and pg-bursty registered
  ([ADR-0129](adr/0129-register-a-third-held-out-set-before-the-model-changes-p4-to-p8.md), whose
  table gives each one's claim and what counts against the model; the
  [validation page](validation.md#the-third-set-registered-4-dec-2026) lists them).
- #67 (`028cafcb`): the registering commit's hash recorded.

**What later steps rely on.** The set is measured once P4 to P8 are in, on an engine frozen for
it, and each experiment is read against its neighbour measured in the same campaign, since P3
found the laptop's knees move between days. java-small-heap tests P5's pauses, java-narrow P6,
go-pool-6 P8, pg-read the cost curve P7 replaces and pg-bursty P5's queues. P4 and P7 change every
service's model, so all five test them, and each run is also judged by P2's checks. Replicas are
not covered: they need a load balancer in the stacks, a harness that reads each replica's `/stats`
and calibrated model inputs, which is P10's work.

**Acceptance criteria.**

| Criterion | Status |
| --- | --- |
| The set covers Java's heap and collector, Node.js's CPU that falls with load, Go's pool sizes, bursty traffic, and CPU and replica configurations | met but for replicas, left to P10 |
| Each experiment's claim, and what counts against the model, written before it is measured | met: ADR-0129's table |
| Registered and sealed before any model change of P4 to P8, and never tuned on | met: registered in `1410bcab` (#65), before any commit of P4; a campaign refuses them on an unfrozen engine (`SealsTests`), and only their smoke tests have run |
| Each stack runs: the service answers and counts every request | met: five smoke tests passed on Docker on 4 Dec 2026 |
| A bursty experiment's peak checked against k6's limit (ADR-0128) | met: k6 sent pg-bursty's wave at peaks of up to 9,000 req/s, to an endpoint that does no work, with none dropped, and up to the 7,500 req/s peak each burst averaged at most 2.5 of its 4 CPUs ([the check](../benchmarks/results/trials/2026-12-04-k6-burst-check/README.md)); pg-bursty's peaks are expected near 7,400 req/s |
| Each experiment's one difference pinned by a test | met: `ComposeHeapTests`, `CpusetsTests`, `ComposePoolTests`, `ExperimentsTests` |
| The harness builds and simulates their designs, on passes shaped as their calibrations will be | met: `ThirdSetDesignsTests` |

## P4: host contention fitted per part

**Question (the review, high priority).** The designs run on the laptop's host machine fitted on
a V8 probe (ADR-0095): every part's CPU slows as the machine's busy threads rise, at a sibling
speed of 0.47 and an all-core clock of 0.805, and the inputs are scaled up by the same speed at the
top calibration pass. Do the parts' own counters show that slowdown, and what replaces the penalty?

**Done** (#68, `a1650542`;
[ADR-0130](adr/0130-count-each-parts-cpu-from-its-own-counters-and-drop-the-probes-host-penalty-with-the-tail-model.md),
proposed, which holds every figure). The finding was revalidated part by part on the latest runs.
Every kept run was re-simulated in-sample at #67's head `8235cd01`, with nothing uncommitted (the
engine and the harness of `aa60a0b6`): once on today's model (`resimulate --label 1.6.4-host`) and
once without the host (`BENCH_HOST=off`, `1.6.4-law`). The two were judged by ADR-0126's rules
(`judge --before 1.6.4-host --after 1.6.4-law --calibration`, 97 runs paired, 10 disturbed left
out).

**Scripts.** Each part's own CPU per request comes from each latest run's `measured.json`
(container busy cores over throughput), the model's busy cores from its `comparison.json`, and the
rest from `judge` and `report --dev` on the two labels.

**Found.**
- Each part's own CPU per request does not rise with the machine's load, but on the Python
  services (7% to 16%) and pg-hot-row's PostgreSQL (1.17, where the hot row's lock sets the cost).
  With the host, the model's busy cores just below both knees are 10% to 94% high on most stacks.
- Without the host the busy cores newly pass in 34 runs and newly fail in 1 (p = 1.05e-9): 84 of
  97 counted runs pass, against 51. The knee is not distinguishable (38 runs better, 44 worse, 15
  ties), nor is the shape (5 newly passing, 1 newly failing, p = 0.11), and the bottleneck gets
  worse (3 newly passing, 10 newly failing, p = 0.046). The verdict is "regresses (bottleneck):
  it does not merge as it is".
- Nine runs leave the ladder without the host (java-mixed's, go-mixed's and python-wide's
  protocol-v7 runs, +25% to +81% at the knee the simulation searched). They count in the sign
  test as worse, but medians over the runs on the ladder leave them out: the judge's 15.1% to
  12.9% over 88 runs, and the development page's "13% over 88 counted runs". Counted at their
  searched knees, the 97 counted runs give about 15% with the host and 16% without: the knee gets
  no better.
- The consistency check (0 newly passing, 0 newly failing) cannot show anything for this switch:
  it simulates each calibration's recorded inputs, host included, with the same build on both
  sides.
- Without the host the knees come late wherever the tail sets them (java-mixed +57%, go-mixed
  +81%, chain +45%, python-wide +30%; every latest run's in ADR-0130). The model then saturates only
  when a part's CPUs fill, where the measured knees come with the busiest container at 56%
  (go-mixed) to 94% (python-cores, cache-miss) of its CPUs; on the hot rows and go-pool at 17% to
  25%, where a lock or a pool sets the knee.

**Decision** (ADR-0130).
- **Each part's CPU comes from its own counters:** the cost law (ADR-0093) for the service, the
  top pass for the others. No part needs a contention term of its own to pass the busy-cores
  check. The residuals (PostgreSQL behind as the machine fills on the two busiest stacks, Redis
  ahead past the top calibration pass, pg-mixed's service high) are in ADR-0130; a cost law per
  part, or a contention term for PostgreSQL, is left for after P5.
- **The switch waits for P5.** The default stays on the host until P5 models the tail, and P5's
  change is judged against `1.6.4-host` with the designs off it.
- **P5's targets:** the bottleneck check and the knee. The busy cores must stay where `1.6.4-law`
  has them, 84 of 97 runs.

**Acceptance criteria.**

| Criterion | Status |
| --- | --- |
| The finding revalidated on the kept runs, part by part | met (ADR-0130) |
| The penalty's replacement fitted per part from its own CPU per request under load | met: each part's own counters already hold its contention, and no part needs a term of its own to pass the busy-cores check; PostgreSQL's shortfall on the busiest stacks and Redis's falling cost are left for a cost law per part |
| Judged by ADR-0126's rules on every kept run | met: busy cores much better (p = 1e-9), knee not distinguishable, bottleneck worse (p = 0.046): regresses |
| Nothing merged that regresses | met: the default stays on the host, and the switch is P5's, judged with it |
| Simulator performance | unchanged: no engine or harness change; the speed baseline is recorded |

## P5: the tail, in the model

**Finding (P3, and P4's judgement).** Without the host's penalty (ADR-0130) the model saturates
only when a part's CPUs fill, and its knees come late: the measured knees come with the busiest
container at 56% to 94% of its CPUs. There P3 found the tasks waiting ahead of the handler, for a
CPU, a thread or a connection (java-mixed, go-mixed, python-wide, chain), and pg-mixed's tail in
its database calls. The services' own timings cannot split a database call into PostgreSQL's work
and the wait for it, and no service reports its pool.

**Plan.**
1. **P5a, an instrument ([ADR-0131](adr/0131-record-postgresqls-own-time-in-every-measured-repeat.md)).**
   PostgreSQL's own time in every measured repeat. It needs no service change: ADR-0129 keeps the
   images as registered until the third held-out set is measured.
2. **P5b, evidence.** `tail-check` on the stacks P3 checked, with the instrument: which waits make
   the tail of each, by rules fixed before the checks run, as P3's were.
3. **P5c, a prototype, then a second instrument.** P8's mechanism, tried first as a throwaway
   change to the engine and resimulated in-sample, brought no stack's median knee error closer by
   more than a point. So P5c records how long each container's threads wait for a CPU in every
   measured repeat
   ([ADR-0132](adr/0132-record-how-long-each-containers-threads-wait-for-a-cpu-in-every-measured-repeat.md)),
   to tell P5b's two kinds of hypothesis apart.
4. **P5d, evidence.** `tail-check` on the same stacks with both instruments, by rules fixed before
   the checks run.
5. **P5e, the model.** What the evidence names, with the designs off the host. It is judged by
   ADR-0126's rules against `1.6.4-host`, with P4's targets: the bottleneck check and the knee,
   and the busy cores kept where `1.6.4-law` has them (84 of 97 runs). In three steps:
   - **P5e-a, an instrument in the model
     ([ADR-0133](adr/0133-report-how-much-of-each-parts-cpu-work-waits-for-a-core-when-a-run-asks.md)).**
     A run that asks gets, for each part with a CPU size, how much of its CPU work waits for a
     core, so the model's CPU wait per request can be held against P5d's.
   - **P5e-b, the comparison,** by rules fixed before it runs: the five experiments' kept runs
     resimulated with the designs off the host, and the model's CPU queue held against the
     threads' mean number waiting, which P5d's waits give, at the same busy cores.
   - **P5e-c, the model change** the evidence names, judged as above.

**Acceptance criteria.**

| Criterion | Status |
| --- | --- |
| PostgreSQL's own time recorded per repeat, with no service changed and nothing read inside the measured window | met: merged (#69, `2421a2ac`) |
| The tail's waits attributed per stack, by rules fixed before the checks | met: the rules merged at 12:19:11 UTC (#70), and the first check's file is dated 12:19:37; the verdicts below (#71, `5ac6d0fc`) |
| How long each container's threads wait for a CPU recorded per repeat, with no service changed and nothing read inside the measured window | met: merged (#72, `c5e16b4b`) |
| Whether the threads wait for a CPU more, in total, than a plain queue at the same busy cores, judged per container by rules fixed before the checks | met: the rules merged at 16:29:26 UTC (#73, `650bd617`), and the first check's file is dated 16:30:14; the verdicts below (#75, `4a9f3d74`) |
| The model's own CPU wait per request given for every part with a CPU size, with no other figure changed | met: merged (P5e-a, #76, `b0bb86f7`) |
| Whether the model's CPU queue holds far fewer waiting than the threads at the same busy cores, judged per container by rules fixed before the comparison runs | the rules in review (P5e-b, #77) |
| The model judged better on the bottleneck check and the knee, with the busy cores kept, against `1.6.4-host` and with the designs off the host | planned (P5e) |

### P5a: PostgreSQL's own time

#69 (`2421a2ac`, ADR-0131): every measured repeat records PostgreSQL's own time (`postgres`):
each kind of statement's calls and executor time, the WAL, the commits and each kind of process's
CPU, read before k6 starts and after its run.

### P5b: which waits make each tail

**Done.** The rules in #70 (`6e89b4f1`; word for word: this page at that commit), and the
evidence in #71 (`5ac6d0fc`). One `tail-check` of each of P3's five experiments on `main` at
`6e89b4f1`, on 4 Dec 2026, with ADR-0131's instrument and with `--no-breakdown`, so that its steps
are measured as a campaign measures them. The first file is dated 12:19:37 UTC and the last was
written at 13:20; every file is `dirty: false`, and all 75 repeats carry PostgreSQL's window. The
files are `benchmarks/results/investigations/2026-12-04T12-*-tail.json` and
`benchmarks/results/investigations/2026-12-04T13-*-tail.json`. The verdicts come from
`p5b_analysis.py` beside them, which applies the rules as written. It was last changed at 12:16:58
UTC, before the rules merged; nothing in the repository can show that, since it arrives with the
results. Every other figure comes from `p5b_figures.py`, written after the checks, which decides
nothing and prints each step's figures. The rules call the model step P5c; it is now P5e.

**The rules.** As P3's: investigations, the median of three repeats, judged at 0.9 of the knee and
at the knee, load-dependent where the two disagree. A step is judged on the repeats that have
PostgreSQL's window, and not with fewer than two. At a step:
- P: k6's p95;
- D and Dmed: the p95 and the median of the service's reads from PostgreSQL (`server.timings`'s
  `db_read`), each timed around the pool's checkout, the query and its result;
- X, σ and Xmax: PostgreSQL's executor time on reads (`postgres.statements`, the `read` kind): the
  mean, the standard deviation and the longest run, several read entries combined by their calls;
- Qp: the share of the window PostgreSQL's tasks waited for a CPU (its container's
  `cpuWaitShare`).

On chain the service k6 calls is the gateway, whose timings hold its call to the API but not the
API's to PostgreSQL. There, H6 is not judged.

| | Hypothesis | Supported when | Refuted when |
| --- | --- | --- | --- |
| H6 | A read's tail is outside PostgreSQL's executor: waiting for a connection, the network, a run queue, or PostgreSQL's own parsing and planning | Xmax ≤ D / 2 (no executor run took longer than half the p95 read), or 4(σ² + X²) ≤ 0.01 D² (at most 1% of reads had a run that long, by Markov's inequality on its square) | never |
| H7 | PostgreSQL's executor slows as the load rises | X ≥ 1.5 times X at half the knee | X ≤ 1.2 times X at half the knee |
| H8 | PostgreSQL's tasks wait for a CPU | Qp ≥ 0.10, and higher than at half the knee | Qp < 0.02 |

Anything else is inconclusive.
- H6 holds within one repeat, its own executor figures against its own reads, so it is judged in
  each repeat and the step takes the majority. It cannot be refuted from these figures: only each
  statement's duration could show the tail inside the executor, which ADR-0131 leaves out.
- X is wall time in the executor, so with H8 supported at the same point, H7's rise there is not
  read as PostgreSQL's own contention.
- H8's thresholds are P3's H2's.
- With Node.js's driver (pg-mixed, chain) PostgreSQL parses and plans every read, so the time
  outside the executor holds that as well as the waits.

**Verdicts** (both points agreeing; otherwise each point's):

| | H6: a read's tail outside the executor | H7: the executor slows with the load | H8: PostgreSQL's tasks wait for a CPU |
| --- | --- | --- | --- |
| pg-mixed | **supported** | 0.9 inconclusive (1.49 times X at half the knee), knee refuted (0.97) | 0.9 **supported** (Qp 0.134, 0.0356 at half the knee), knee inconclusive (0.0694) |
| java-mixed | **supported** | inconclusive (1.29 and 1.25) | **supported** (0.246 and 0.268; 0.0443 at half) |
| go-mixed | **supported** | refuted (1.14 and 1.14) | **supported** (0.150 and 0.189; 0.0453 at half) |
| chain | not judged | refuted (1.07 and 1.04) | inconclusive (0.0533 and 0.0643) |
| python-wide | **supported** | refuted (1.00 and 1.07) | inconclusive (0.0294 and 0.0401) |

**Found.**
- **Four of the five stacks dropped requests below their committed knees**: from 0.75 of
  pg-mixed's knee, from 0.9 of java-mixed's and go-mixed's, and once at 0.75 of chain's; none on
  python-wide. A drop means every virtual user k6 holds was busy at once: the stack, or k6, fell
  behind, and no steady-state queue describes the repeat. Near a knee the p95 jumps between
  repeats: pg-mixed's is 23, 311 and 370 ms at 0.9 of its knee.
- **The testbed's CPU per request moved by up to a third in a day.** Against the committed runs at
  the same load up to the knee, java-mixed's service cost 17% to 32% more and its PostgreSQL 33%
  to 40%, where P3 found them within a few per cent on 3 Dec. Only on pg-mixed does that show as
  missing capacity: its service cost 33% and 35% more at 0.75 and 0.9, and at 0.9 its one CPU
  filled.
- **H6 in all four stacks where it is judged.** At the reads' p95 the time outside the executor,
  D − Xmax, is 288 ms at 0.9 of pg-mixed's knee and 21.8 ms at its knee, 70.7 and 64.2 ms on
  java-mixed, and 20.2 ms at go-mixed's knee. At 0.9 of go-mixed's knee (D 10.4 ms) and on
  python-wide (D 1.94 and 2.39 ms) only Markov's condition held. A typical read's time outside it
  (Dmed − X) is 0.206 to 0.582 ms, except at 0.9 of pg-mixed's knee (137 ms), where the median read
  waited too.
- **H7 supported in none.** PostgreSQL's mean executor time on a read stays between 0.0256 and
  0.0506 ms at every step of every stack. No slowdown of a statement with the load is modelled.
- **H8 on java-mixed and go-mixed, and at 0.9 of pg-mixed's knee.** PostgreSQL's tasks wait for a
  CPU 25% and 27% of the window on java-mixed, 15% and 19% on go-mixed, and 13% at 0.9 of
  pg-mixed's knee, with about half of its two CPUs busy.
- **Beside the rules** (figures chosen after the checks, which decide nothing):
  - By a Markov bound on `pg_stat_database`'s `active_time`, by the step's median most of the
    slowest reads spent most of their time outside PostgreSQL's statements on pg-mixed and
    java-mixed and at go-mixed's knee. At 0.9 of go-mixed's knee and on python-wide the bound says
    nothing. Outside the statements lie the pool's queue, the service's wait for a CPU (or for
    Node.js's event loop), the network, and a backend's wait to be scheduled.
  - One repeat had a stall in PostgreSQL: go-mixed's third at 1.1 of its knee (p95 467 ms, 24,967
    requests dropped), whose WAL syncs took three times as long (3.99 ms against 1.21 and 1.23).
  - A plain CPU queue (M/M/c) at the services' busy cores waits a few milliseconds at most at the
    p95: 2.64 and 2.32 ms on java-mixed's service against reads' p95s of 90.7 and 79.1 ms, 0.465
    and 0.477 ms on go-mixed's against 10.4 and 32.4. On python-wide it is the size of its reads'
    p95 (1.45 and 2.19 ms against 1.94 and 2.39), but its reads are not its tail (D / P 0.133 and
    0.0429). On PostgreSQL it is under 0.6 ms.
  - Near a knee a step's p95 varies several-fold between repeats, some with every container's CPU
    per request higher (pg-mixed at 0.9: its service 33%, PostgreSQL 55% and k6 47% more) and many
    without (go-mixed's and python-wide's near their knees).

**What the model step takes from it.**
- **No slowdown of PostgreSQL's statements** (H7 supported in none).
- **pg-mixed's requests wait for its one CPU,** one event loop, the model's own mechanism. At 0.9
  of its knee, at 98% busy, a plain one-server queue waits 14.4 ms on average and 43.7 ms at the
  p95, and the slow repeats are those where its CPU filled and k6's throughput fell short of the
  4,440 req/s offered. At 0.75, in the repeat that dropped nothing (88% busy), that queue's p95
  wait is 5.93 ms where k6's p95 was 81.1 ms: a backlog that needs a stall, or a stretch of lower
  capacity, which these figures do not show.
- **java-mixed's and go-mixed's tail is not a plain CPU queue's.**
  - At 0.9 of the knee and at the knee, all of java-mixed's repeats and four of go-mixed's six
    dropped requests, with their services' CPUs 76% to 83% and 54% to 58% busy on average over the
    window. A plain queue at those shares almost never holds a thousand requests at once (C·ρ^k at
    k = 1,000 is below 10^−80), where a drop means k6's 1,215 to 1,567 virtual users were all
    busy.
  - Where nothing was dropped, a plain queue's p95 wait is short beside the reads' p95: at 0.75,
    1.23 ms against D of 3.59 ms on java-mixed, 0.407 against 2.20 on go-mixed.

  Two kinds of hypothesis remain, which these figures cannot tell apart:
  - something that holds a request across many short waits: a connection held while its thread
    waits for a CPU, or a thread held while its request waits for a connection. That is P8's
    mechanism, which the engine lacks: it holds a database connection for PostgreSQL's own time
    only (`Operation.java`), and runs all of a request's CPU before its calls (`Serving.java`);
  - waits longer than a plain queue's: correlated bursts, a pool releasing many waiters at once,
    a collector's pause.
- **python-wide's tail is not in its reads** (P3 found it in its connections and in k6). chain's
  is not judged here; its gateway's handler p95 is 5.23 ms against k6's 13.8 ms at 0.9 and 8.78
  against 28.2 at the knee, so its tail is now mostly outside the handler.
- **The services report no pool.** Their images stay as registered until the third held-out set
  is measured (ADR-0129), so the model takes the pools from their configuration and these
  figures, not from a measured pool wait.
- **Repeats differ,** so the model's change is judged on the kept runs, paired within a campaign
  (ADR-0126), as P3 concluded. A controlled testbed is P9's.

### What `cpuWaitShare` measures

#74 (`1254e62e`) corrected how P3, P5b and ADR-0132 described the share.
- **What it is.** A container's `cpuWaitShare` is cpu.pressure's "some" over the window. The kernel
  tracks "some" on each CPU, true while a task waits on that CPU, and averages it over the cpuset,
  weighted by each CPU's non-idle time (`kernel/sched/psi.c`, whose header documents it). So on c
  busy CPUs one waiting task counts 1/c: it is not the share of the window in which at least one
  task waited. On one CPU (the Node.js services: pg-mixed's and chain's two) the two are the same.
  Checked in the VM that runs Docker Desktop's 6.18 kernel, with CPU-bound tasks pinned to CPUs
  and `/proc/pressure/cpu` read: with one task waiting throughout, by schedstat, the share read
  0.99 for 2 tasks on 1 CPU, 0.50 for 3 on 2, and 0.25 for 5 on 4.
- **The verdicts stand.** P3's H2 and P5b's H8 set thresholds on the figure as measured, which
  understates the "at least one waited" share on several CPUs. So their supported verdicts are, if
  anything, conservative, and neither refuted anything on a container with several CPUs.
- **The comparison with a plain queue changes.** A plain queue whose waiting tasks are spread one
  per CPU reads (1/c)·Σ_{k≥1} min(k, c)·C(1 − ρ)ρ^k, with ρ = a/c, not C·a/c. Against it, at 0.9 of
  the knee and at the knee (`p5b_figures.py` prints both):
  - java-mixed's service: 1.25 and 1.27 (P5b gave 1.14 and 1.15);
  - go-mixed's: 1.41 and 1.35 (1.09 and 1.07);
  - python-wide's: 2.41 and 1.87 (1.38 and 1.21);
  - PostgreSQL: 0.967 to 3.79 (0.68 to 2.27).

  The share was higher than a plain queue's: either more of the cpuset's CPUs had a task waiting,
  on average (more often, or on more CPUs at once), or the container used its CPUs unevenly, which
  the weighting counts more. These ratios are not bounds either way: crowding waiting tasks onto
  fewer busy CPUs lowers the measured share, and a task waiting on one CPU while another runs none
  of the container's tasks raises it. The plain queue's waits themselves, and P5b's point that
  they are short beside the reads' p95, do not change. P5d's rules judge the total wait, and report
  the share only as a hint.

### P5c: a prototype, then a second instrument

- **The prototype**
  ([trials/2026-12-04-p5c-prototype](../benchmarks/results/trials/2026-12-04-p5c-prototype/README.md),
  which has the figures), a throwaway change to the engine at `6e89b4f1`: P8's mechanism, a
  connection held by its caller from the moment it takes one until it has a CPU again after the
  answer (a pool of 10 per link), and half of a request's CPU after its calls, fixed before any
  run. Resimulated in-sample on the kept runs of java-mixed, go-mixed, pg-mixed and chain with the
  designs off the host, it brought no stack's median knee error closer by more than a point. The
  likely reason, not measured: in the model the waits a connection is held across are short below
  the knee, so a pool of 10 never fills before the CPU does. P8 keeps its mechanism.
- **The instrument** (#72, `c5e16b4b`;
  [ADR-0132](adr/0132-record-how-long-each-containers-threads-wait-for-a-cpu-in-every-measured-repeat.md),
  proposed). Each modelled container's threads' time on a CPU, time waiting for one, and runs, per
  repeat (`threads`), read from each thread's `/proc/<pid>/task/<tid>/schedstat` inside
  PostgreSQL's window and outside the measured one. With the requests the service served over the
  same span it gives the wait per request, which holds against a plain queue's at the same busy
  cores whatever the bursts: in M/M/c a request waits C·s/(c − a) however its CPU s is split. It
  cannot see a runtime's own queue (Node.js's event loop, Go's goroutines), so it speaks for
  java-mixed's and python-wide's services and for PostgreSQL.

### P5d: how long the threads wait for a CPU

**Done.** The rules in #73 (`650bd617`), with
`benchmarks/results/investigations/p5d_analysis.py`, which applies them, and the evidence in #75
(`4a9f3d74`). One `tail-check` of each of P3's five experiments at the default shares of each
one's latest measured knee, on `main` at `650bd617`, with ADR-0131's and ADR-0132's instruments
and `--no-breakdown`, on 4 Dec 2026: the rules merged at 16:29:26 UTC, the first file is dated
16:30:14 and the last was written at 17:34. Every file is `dirty: false`. They are
`benchmarks/results/investigations/2026-12-04T16-*-tail.json` and
`benchmarks/results/investigations/2026-12-04T17-*-tail.json`.
- The verdicts and the threads' figures come from `p5d_analysis.py`, unchanged since it merged.
  Its output, every repeat at every step with the figures the rules report, is the per-repeat
  report they ask for. Its marks at steps other than 0.75 and 0.9 of the knee are not verdicts.
- k6's p95s, the dropped requests, the comparison with P5b's checks and the CPU per request come
  from the files themselves.

**The rules**, fixed before the checks ran. These are investigations: nothing is tuned on them,
and no model change is judged by them.
- **Where the rules are judged.** At 0.75 and 0.9 of the knee, on the repeats that kept up: k6
  dropped no request and none failed. A plain queue's mean describes a steady state. In P5b's
  checks 13 of the 30 repeats at 0.9 and the knee dropped requests.
- **A repeat is judged for a container only where its readings and its window agree:** the
  container's CPU per request over the readings (`runMs` over the requests served) is within 10%
  of its busy cores over k6's throughput in the window, and the service's handler p95, which spans
  k6's warm-up too, is not above k6's p95. Otherwise the warm-up, or the readings' extra seconds,
  weigh in W and not in M.
- **A step's verdict** is that of most of its judged repeats: two of three, or both of two. With
  fewer than two judged repeats it is not judged.
- **The experiment's verdict.** Where both points are judged and agree, they give it. Where they
  disagree, it reads as load-dependent. A verdict from one point alone holds for that load only,
  and is marked as that point's.
- **What is judged where.** The containers whose threads' waits the kernel sees: java-mixed's
  service (Java's threads), python-wide's (gunicorn's processes), and PostgreSQL on all five
  stacks. Node.js's services (pg-mixed's, chain's two) and Go's (go-mixed's) wait in their
  runtimes, out of the kernel's sight: their figures are reported, not judged.

With, for a container in a repeat:
- W: its threads' wait for a CPU per request, `threads.<container>.waitMs` over the requests the
  service served between the readings (`server.timings.handler.count`, which counts k6's warm-up
  as well as its window);
- M: a plain queue's mean wait per request at the same busy cores, C·s/(c − a). Here c is the
  container's cpuset CPUs (the file's `environment.cpusets`), a its busy cores in the window
  (`resources.containers.<container>.cores`), s = a over k6's throughput, and C Erlang's C
  formula at c and a. Where a ≥ c it is not defined, and the repeat is not judged for that
  container;
- R = W / M: how many times a plain queue's wait its threads waited, in total.

| | Hypothesis | Supported when | Refuted when |
| --- | --- | --- | --- |
| H9 | The container's threads wait for a CPU more, in total, than a plain queue at the same busy cores | R ≥ 3 | R ≤ 1.5 |

Anything else is inconclusive.
- **Why these lines, and why the wait per request.** A plain queue gives R = 1 on average. R ≤ 1.5
  is a queue that waits at most half as much again as that, in total; R ≥ 3 one that waits far
  more, whether more often or for longer. In M/M/c a request waits C·s/(c − a) on average however
  its CPU is split into bursts (ADR-0132), so R needs no count of the bursts. The waits include the
  threads that serve no request (a collector's, a compiler's), as the busy cores do.
- **The model's own CPU queue is not the plain one.** The designs send evenly spaced arrivals, as
  k6 does (`arrivalProcess: deterministic`, `Designs`). The engine runs a request's CPU as one
  burst before its calls (`Serving`), and queues it first come, first served, on whole cores
  (`Cores`). Evenly spaced arrivals and one burst each make it wait less than a plain queue at the
  same busy cores. So the verdicts place the threads against a plain queue, not against the model,
  and P5e compares W with the model's own CPU wait per request at the same busy cores, whatever the
  verdict.
- **What a refutation says.** It is a bound at the loads judged, in the repeats that kept up: there
  the threads waited at most 1.5 times a plain queue's in total. It is a bound against a plain
  queue, not against the model's, which waits less. It says nothing of how the waits were spread
  (a mean, not a distribution; ADR-0132), nor of the repeats that fell behind.
- **Reported beside the verdicts,** in every repeat, those not judged included and marked: W, M
  and R; W against k6's p95 P, and on PostgreSQL against the reads' p95 D where the service times
  its reads; each container's runs per request, wait per run, and threads started and ended; the
  Node.js and Go services' figures; and S, a hint at whether the threads waited more often or for
  longer, not judged: the container's `cpuWaitShare` over a plain queue's with its waiting tasks
  spread one per CPU (above). Where the kernel crowds waiting tasks onto fewer CPUs, the share
  reads lower for the same waits.
- **W against the p95.** Where W ≤ P/40 (D/40 on PostgreSQL where the service times its reads),
  the threads' waits are too small in total to make the p95: if each request carried its own
  threads' waits, Markov's inequality would leave fewer than 5% of requests waiting half the p95
  on them. A thread whose wait delays many requests escapes that bound (Tomcat's poller hands
  every request to a worker), and these figures cannot see it. At a step, W is above P/40 when it
  is in most of its judged repeats, two of three or both of two.
- **What P5e takes from it.** Whatever the verdict, P5e first holds W against the model's own CPU
  wait per request at the same busy cores. W is the figure to match, and S a hint at its kind.
  - **H9 supported, with W above P/40 (D/40) at the step:** the threads wait far more even than a
    plain queue's, enough that they could make the p95. Before modelling it, P5e rules out the
    testbed's own mechanisms, which a model of the design should not carry:
    - imbalance between the cpuset's CPUs, each of which has its own run queue;
    - the host taking the VM's CPUs (Windows schedules them, and ADR-0130 takes the host off the
      designs).
  - **H9 supported, with W at most P/40:** the waits are more than a plain queue's but too small,
    in total, to move the p95 or the knee. P5e leaves them out, unless a thread whose wait delays
    many requests is shown to carry them.
  - **H9 refuted:** a bound against a plain queue, as above. Where the model's queue waits less
    than W, and W is above P/40 (D/40), that gap comes first. Where it waits about as much, and
    the stack's p95 at those loads still holds tens of milliseconds, P5e looks elsewhere:
    - for waits that hold no CPU (a connection, a lock, the network);
    - for a thread whose wait delays many requests;
    - on PostgreSQL, for the service's own CPU queue, which these rules do not judge on Go's and
      Node.js's runtimes.
  - **Load-dependent:** each point's verdict is read for its own load.
  - **Inconclusive, or not judged:** no verdict for P5e; W is still held against the model's queue.

**Results.**

*More repeats fell behind than in P5b's checks:* k6 dropped requests in 2 of the 15 repeats at
0.75 of the knee, 6 of 15 at 0.9 and 11 of 15 at the knee, against P5b's 3, 6 and 7. At 0.9 of
pg-mixed's and java-mixed's knees two of three repeats fell behind, so those steps are not judged.
java-mixed's p95 at 0.9 of its knee was 481, 315 and 10.0 ms, the first two falling behind.

*python-wide ran slower and costlier* than in P5b's checks four hours earlier. It fell behind in
one repeat at 0.9 and in all three at the knee, where P5b's dropped nothing, and its step's median
p95 was 20.0 ms against 5.56 at 0.75, and 108 against 14.6 at 0.9. Its CPU per request was higher
at every step in each container: its service 26% at 0.75 and 21% at 0.9 (9% at half the knee),
PostgreSQL 29% and 31% (8%). At 0.75 and 0.9 the other stacks' moved both ways: java-mixed's 7% to
9% lower, go-mixed's within 2%, pg-mixed's 15% to 41% lower, chain's within 6%. These figures name
no cause.

*Verdicts by the rules,* with R in each judged repeat, in the order they ran (a step needs two):

| Container | 0.75 of the knee | 0.9 of the knee | H9 |
| --- | --- | --- | --- |
| java-mixed's service | inconclusive (2.38, 2.47) | not judged: one repeat kept up (2.08) | inconclusive, at 0.75 only |
| java-mixed's PostgreSQL | **supported** (3.43, 3.15) | not judged: one kept up (2.51) | **supported**, at 0.75 only |
| python-wide's service | **supported** (2.71, 3.45, 3.47) | inconclusive (1.39, 1.82: no majority) | load-dependent |
| python-wide's PostgreSQL | not judged: readings and window disagree in all three | **supported** (4.27, 4.38) | **supported**, at 0.9 only |
| pg-mixed's PostgreSQL | inconclusive (1.66, 2.23) | not judged: one kept up (1.36) | inconclusive, at 0.75 only |
| go-mixed's PostgreSQL | inconclusive (2.96, 2.98) | inconclusive (2.69, 2.80) | inconclusive |
| chain's PostgreSQL | **supported** (3.85, 3.89, 3.74) | **supported** (3.89, 3.26, 2.99) | **supported** |

Where readings and window disagree (python-wide's PostgreSQL at 0.75, and one of go-mixed's
repeats there), PostgreSQL's CPU per request from the readings was 10.5% to 11.2% below the
window's, just outside the rules' 10%.

No step refuted H9. Across the 26 judged repeats R runs from 1.36 to 4.38, with a median of 2.97:
11 at 3 or more, and 2 at 1.5 or less, both at 0.9 (pg-mixed's PostgreSQL, python-wide's service).

*How large the waits are,* in the judged repeats. W is the threads' wait for a CPU per request, M
a plain queue's at the same busy cores (ms):

| Container | 0.75 of the knee | 0.9 of the knee |
| --- | --- | --- |
| java-mixed's service | W 0.35 to 0.479, M 0.142 to 0.201 | its one judged repeat: W 0.39, M 0.188 |
| java-mixed's PostgreSQL | W 0.0629 to 0.0907, M 0.02 to 0.0265 | its one judged repeat: W 0.0628, M 0.025 |
| python-wide's service | W 1.09 to 1.31, M 0.316 to 0.484 | W 1.31 to 1.35, M 0.722 to 0.972 |
| python-wide's PostgreSQL | not judged | W 0.0754 to 0.0807, M 0.0172 to 0.0189 |
| pg-mixed's PostgreSQL | W 0.0201 to 0.0356, M 0.0121 to 0.016 | its one judged repeat: W 0.0329, M 0.0243 |
| go-mixed's PostgreSQL | W 0.062 to 0.0658, M 0.021 to 0.0221 | W 0.0898 to 0.0925, M 0.033 to 0.0334 |
| chain's PostgreSQL | W 0.0492 to 0.0629, M 0.0132 to 0.0163 | W 0.0609 to 0.0911, M 0.0203 to 0.0234 |

W against the p95, in fortieths: k6's p95 P for the services, and for PostgreSQL on chain, whose
gateway times no read; the reads' p95 D for PostgreSQL on the other four. A step is above when
most of its judged repeats are:

| Container | 0.75 of the knee | 0.9 of the knee |
| --- | --- | --- |
| java-mixed's service | above (1.27, 1.26) | not judged |
| java-mixed's PostgreSQL | above (1.07, 1.40) | not judged |
| python-wide's service | above (1.15, 2.18, 2.35) | not above (0.62, 0.48) |
| python-wide's PostgreSQL | not judged | not above (0.80, 0.78) |
| pg-mixed's PostgreSQL | not above (1.33, 0.96: a tie is not above) | not judged |
| go-mixed's PostgreSQL | above (1.81, 1.76) | not above (0.43, 0.39) |
| chain's PostgreSQL | not above (0.25, 0.30, 0.38) | not above (0.03, 0.08, 0.21) |

In the judged repeats the wait per request was at most 5.9% of k6's p95: 1.14 ms against 19.3 ms,
on python-wide's service at 0.75, whose p95 had risen since P5b's checks.

*The steps the rules do not judge,* as the script prints them, with no verdict:
- At half the knee no repeat fell behind, and R was 3.58 to 21.3 in every repeat of every judged
  container: the threads waited several times a plain queue's where a plain queue barely waits.
  - python-wide's service waited 0.803 to 0.859 ms per request (R 17.0 to 21.3), about a fifth of
    k6's p95 of about 4 ms.
  - java-mixed's service waited 0.214 and 0.366 ms (R 3.58 and 3.85) in the two repeats whose
    readings and window agree. In its first repeat, the JVM's first, marked not judged, it waited
    1.6 ms (R 6.31), with its readings 15% above the window and 177 threads started.
  - PostgreSQL waited 0.0233 to 0.0809 ms on every stack (R 4.26 to 9.29).
- At the knee and at 1.1 of it, where 24 of the 30 repeats fell behind, R was 0.534 to 7.54. A
  repeat that fell behind is no steady state, so there R is no comparison with a plain queue.

*Beside the verdicts, not judged:*
- **S** was 1.14 to 3.90 in the judged repeats, above 1 in all 26: on average more of the cpuset's
  CPUs had a task waiting than in a plain queue, or the container used its CPUs unevenly, which
  the kernel's weighting raises (as PostgreSQL's may at 0.4 to 0.8 busy cores of its two). In 24
  of the 26 S was below R: more tasks waited at once on a CPU than in a plain queue that spreads
  them one per CPU. Bursts do that; so does crowding onto CPUs that all stay busy, which adds no
  wait. The imbalance P5e must rule out, a task waiting on one CPU while another runs none of the
  container's tasks, would raise S at least as much as R, so as a hint S points to bursts rather
  than to that imbalance. The two others are python-wide's service at 0.9.
- **Runs per request:** 3.89 to 3.99 in java-mixed's service, 4.87 to 7.53 in python-wide's and
  1.25 to 1.31 in PostgreSQL, each run waiting 0.0901 to 0.12 ms, 0.145 to 0.278 ms and 0.016 to
  0.0709 ms on average. The model runs a request's CPU as one burst.
- **Processes started.** On pg-mixed and chain PostgreSQL started 9 or 10 processes in every
  repeat; on the other three stacks, none in most repeats. Their Node.js services' pools of 10
  (`PG_POOL: "10"` in `benchmarks/compose.yaml`) likely close their connections between repeats,
  which start 36 to 40 s apart around k6's 25 s, and each warm-up opens them again, a new process
  each: node-postgres closes a connection idle for 10 s by default (`idleTimeoutMillis`, which
  `benchmarks/service/server.js` does not set).
- **The Node.js and Go services.** Their requests wait in their runtimes, so their threads' R says
  nothing about their requests' waits. At 0.75 and 0.9 Node.js's threads waited 0.00459 to 0.0511
  times a plain queue's and ran 0.407 to 1.05 times per request: an event loop serves several
  requests in a run. Go's ran 2.61 to 3.98 times per request there, and waited 0.943 to 1.18
  times a plain queue's in the repeats that kept up, 1.56 to 1.99 times at half the knee.

**What P5e takes from it,** by the rules' branches above. W is the figure to match, held against
the model's own CPU wait per request at every step measured, since half the knee, which the rules
do not judge, shows the largest R.
- **chain's PostgreSQL, and python-wide's at 0.9** (H9 supported, W at most a fortieth of the
  p95): their threads waited about 3 to 4.4 times a plain queue's, but too little in total to move
  the p95 or the knee. P5e leaves them out, unless a thread whose wait delays many requests is
  shown to carry them.
- **java-mixed's PostgreSQL and python-wide's service, at 0.75** (H9 supported, W above a
  fortieth): waits that could make the p95. Before modelling them, P5e rules out imbalance between
  the cpuset's CPUs and the host taking the VM's CPUs.
- **The rest, inconclusive or not judged:** java-mixed's service; pg-mixed's and go-mixed's
  PostgreSQL; python-wide's service at 0.9; java-mixed's PostgreSQL at 0.9 and python-wide's at
  0.75. No verdict for P5e; their W is still held against the model's queue.
- **Nothing was refuted,** so no rule sends P5e elsewhere yet. The repeats that fell behind are not
  judged, and at 0.9 of pg-mixed's and java-mixed's knees two of three did, leaving those steps
  without a verdict. In those repeats W was higher: java-mixed's service waited 2.33 and 1.18 ms
  per request, against 0.39 in the repeat that kept up. These figures cannot tell whether those
  waits led to the fall or followed it.

### P5e-a: the model's own CPU queue

#76 (`b0bb86f7`). By P5d's rules, P5e first holds W against the model's own CPU wait per request
at the same busy cores. The engine queued a part's CPU work for a free executor, first come, first
served, where its handlers outnumber its whole cores (`Cores`), but recorded no wait. Now it counts
the work that finds no executor free, and a run that asks gets it
([ADR-0133](adr/0133-report-how-much-of-each-parts-cpu-work-waits-for-a-core-when-a-run-asks.md)):
- A whole run asked with `RunRequest.withCpuQueues()` gets a top-level `cpuQueues`: for each part
  with a CPU size, the mean number of pieces of its CPU work waiting for a free executor over the
  window, 0 where none waits.
- Divided by the rate of requests the stack serves, a part's CPU queue is the CPU wait each request
  spent at that part, summed over its instances, its operations or commands and a database's
  replica applies (Little's law). That is W's counterpart: a container's threads' total wait over
  the requests the service served.
- The section is outside the parts the result digest covers. A run that asks keeps its own digest,
  which is the one a run that does not ask gets, and every other figure. The engine stays 1.6.4.
- A service on one core, 80% busy with constant 10 ms bursts arriving at random, holds M/D/1's 1.6
  waiting, within four standard deviations of ten-minute runs across twelve seeds; a database on
  one core, half busy, holds M/D/1's 0.25 the same way (`CpuQueueTests`).

P5e-b's rules, fixed before any run asks for the section, come next, with the harness's reading of
it.

**P5e-b's decision rules, fixed before its comparison runs.** This part, with
`benchmarks/results/investigations/p5e_analysis.py` which applies it and the harness's
`resimulate --cpu-queues`, was merged before the model's CPU queues were asked for on P5d's five
experiments. Every check under the label is dated after the merge, and its provenance names a
commit that contains these rules.

- **What runs.** For each of P5d's five experiments, from the repository's root:

      BENCH_HOST=off ./gradlew :archsim-benchmarks:run \
        --args="resimulate --only <experiment> --label 1.6.4-law-cpu-queues --cpu-queues"

  The designs are off the host, as `1.6.4-law`'s are. Asking for the CPU queues changes no other
  figure of a step (`SimulationsTests`; the engine's `CpuQueueTests`). Nothing is tuned on it.
- **Which check.** The experiment's latest kept run, the one whose knee P5d's checks used: the check
  whose `results` is the experiment's own folder. The script stops, judging nothing, unless:
  - that check is under the label, and its inputs name no host;
  - each of its steps carries the CPU queue of each judged container's part;
  - its inputs and each of its steps, `cpuQueues` aside, are `1.6.4-law`'s check of the same
    calibration.

  The last shows that the run was off the host, that asking changed nothing, and that nothing else
  moved since `1.6.4-law` was simulated. If the script stops, no verdict is drawn: the cause is
  recorded, and these rules are amended in a pull request of their own before the comparison runs
  again.
- **The model's queue at the same busy cores.** Each simulated step gives each container's part
  (`ContainerNodes`: a service is `api` or `gateway`, PostgreSQL `db`) its busy cores and its CPU
  queue, the mean number of pieces of its CPU work waiting for a free executor (ADR-0133).
  - Qm, for a repeat of P5d's, is that queue interpolated linearly at the container's busy cores in
    the repeat, between the two steps that bracket them.
  - Only the steps from the lowest load are used, while the part's busy cores rise and the model
    keeps up: its throughput within 1% of the offered load, since a mean queue describes a steady
    state.
  - A repeat outside those steps is not compared.
- **The threads' queue.** L = W × X / 1,000 is the mean number of the container's threads waiting
  for a CPU: P5d's W, in milliseconds per request, times k6's throughput X in the repeat.
- **The ratio.** G = L / Qm is how many times the model's queue the threads' was, at the same busy
  cores. It is R's counterpart: R is L over a plain queue's mean number waiting. A ratio of
  numbers waiting leaves out the CPU each request costs, which differs between the testbed and the
  model.
  - This departs on purpose from the words of P5d's rules, which hold W against the model's CPU
    wait per request. At the same busy cores that ratio is G times the testbed's CPU per request
    over the model's, so it would judge the calibration as well as the queue.
  - W stays what a model of the threads' waits must match, once its CPU per request is the
    testbed's.

  Where Qm is 0 to the report's four decimals and L is not, G is infinite; where both are 0,
  the repeat is not compared.
- **Where it is judged.** On the repeats P5d judged, at 0.75 and 0.9 of the knee, for the
  containers P5d judged; a step and the experiment take their verdicts as P5d's rules do. Every
  other repeat is printed and marked with why it is not judged: another point, not judged by P5d's
  rules, or not compared. Node.js's and Go's services are printed without a verdict.

| | Hypothesis | Supported when | Refuted when |
| --- | --- | --- | --- |
| H10 | The model's CPU queue holds far fewer waiting than the container's threads, at the same busy cores | G ≥ 3 | G ≤ 1.5 |

Anything else is inconclusive, and the page says so.

- **What is already known.**
  - The lines are H9's. Where the model's queue is no longer than a plain queue's at the same busy
    cores, G is at least R. The rules expect that, from the model's evenly spaced arrivals and one
    burst a request. So where H9 was supported, H10 will be too, unless the model's queue proves
    longer than a plain one.
  - What the comparison adds is how large G is, the factor a model of the threads' waits must
    close, and verdicts where H9 was inconclusive.
  - One judged step falls outside the model's steps already. One of the two repeats P5d judged at
    0.9 of python-wide's knee ran PostgreSQL at 0.538 busy cores, above the highest step `1.6.4-law`
    simulated while its database's busy cores rose (0.532, at 2,793 req/s). That step will not be
    judged.
- **What P5e-c takes from it,** at each step judged, as P5d's rules read a step:
  - **H10 supported, where P5d found W above a fortieth of the p95** (java-mixed's service and
    PostgreSQL, python-wide's service and go-mixed's PostgreSQL, at 0.75): the model's queue holds
    far too little where the waits could make the p95.
    - P5e-c gives the model's CPU queue the threads' kind of wait: their several runs a request
      (P5d: 3.9 to 7.5 on the services), or a scheduler that shares a core (S2). P5e-c's own rules,
      fixed before it runs, choose between them.
    - It first rules out the testbed's own mechanisms where P5d's rules ask it to: java-mixed's
      PostgreSQL and python-wide's service, at 0.75.
  - **H10 supported, where W was at most a fortieth of the p95:** a gap too small to move the p95
    or the knee. It is recorded against P2's latency shape, and not modelled for the knee.
  - **H10 refuted at a step:** the model's queue holds about as many as the threads at that load.
    There P5e-c looks elsewhere for what sets the knee.
  - **Inconclusive, or not judged, at a step:** no verdict for that step.
  - **Load-dependent:** each point's verdict is read for its own load.
  - **At every step,** judged or not, the page sets L beside Qm, half the knee included. There
    P5d found the threads waiting 3.6 to 21 times a plain queue's.

## P6 to P10, S1-S5

Each section is written when its pull request opens: the finding revalidated against `main`, its
scope, its acceptance criteria, then its results. The smaller findings:

- S1: recompute the progress of running CPU work when the host's busy count changes.
- S2: CPU scheduling closer to the operating system's (processor sharing) for thread pools.
- S3: lock waits and layered pool holding times in the instant estimate.
- S4: confirm a calibration pass that ends the staircase by a repeat.
- S5: the cost law's extrapolation, unless P7 removes it.
