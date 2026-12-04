# Accuracy improvement programme

The plan and the state of the programme that follows the simulation accuracy review of
2 Dec 2026. Each recommendation lands in a pull request of its own, and each pull request updates
this page, so that the programme can be resumed from it alone: what is done, what is next, what
each step must show, and what it found.

[docs/validation.md](validation.md) holds the evidence; this page holds the plan, the status and
the figures that judge each step.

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
The engine's own speed is `./gradlew :archsim-engine:speed`'s, recorded before the first engine
change (P4).

## Recommendations

| # | Recommendation | Depends on | Status | Branch | Pull request | Merged as |
| --- | --- | --- | --- | --- | --- | --- |
| P1 | Calibration residuals and consistency checks | - | merged | `feat/calibration-consistency-check` | [#54](https://github.com/dante0747/archsim/pull/54) | `677e6314` |
| P2 | Evaluation criteria beyond the knee: CPU per step, latency shape, bottleneck | P1 | merged | `feat/mechanism-checks`, `feat/judge-model-change` | [#56](https://github.com/dante0747/archsim/pull/56), [#57](https://github.com/dante0747/archsim/pull/57) | `e2f00d8f`, `6e629aa4` |
| P3 | Tail-latency mechanisms: instrumentation, experiments, evidence | P2 | merged | `feat/tail-instruments`, `docs/tail-rules`, `fix/tail-check-measured-held-out`, `fix/tail-check-service-image`, `docs/tail-evidence`, `feat/breakdown-in-investigations-only` | [#58](https://github.com/dante0747/archsim/pull/58), [#59](https://github.com/dante0747/archsim/pull/59), [#60](https://github.com/dante0747/archsim/pull/60), [#61](https://github.com/dante0747/archsim/pull/61), [#62](https://github.com/dante0747/archsim/pull/62), [#63](https://github.com/dante0747/archsim/pull/63) | `dbdf7a58`, `e2d5f567`, `b21b8e65`, `a1793535`, `a779dfd0`, `12edf520` |
| H3 | Third held-out set, registered and sealed | P3 | merged | `feat/bursty-arrivals`, `feat/register-third-held-out-set`, `chore/record-third-set-commit` | [#64](https://github.com/dante0747/archsim/pull/64), [#65](https://github.com/dante0747/archsim/pull/65), [#66](https://github.com/dante0747/archsim/pull/66) | `a223cb2a`, `1410bcab` |
| P4 | Host contention model fitted per part | H3, P3 | planned | - | - | - |
| P5 | The tail mechanisms P3 finds, in the model | H3, P3, P4 | planned | - | - | - |
| P6 | Critical-path CPU apart from background CPU | H3 | planned | - | - | - |
| P7 | Mechanistic wake-up overhead in place of the rate-indexed cost curve | H3 | planned | - | - | - |
| P8 | Client connection pools per caller replica, CPU in segments around calls | H3 | planned | - | - | - |
| P9 | Bare-metal Linux testbed | owner's approval for hardware | planned | - | - | - |
| P10 | Experiments where dynamics decide, and a reference application | P8, parallel fan-out | planned | - | - | - |
| S1-S5 | Smaller findings (see below) | P4-P7 | planned | - | - | - |

## P1: calibration residuals and consistency checks

**Finding.** The harness's anchor sets the client's latency so that the model's median at the
top calibration pass equals the measured one, floored at zero, and records the gap it cannot close
(`residualMs`), which nothing read. In 13 of the 14 latest calibrations the model is slower than
its stack there before any client network; python-wide's model is saturated at its own top pass.

**Scope.** `calibration-check` simulates every kept run's model at each calibration rate and
writes `calibration-check.json`: p50, p95, success and per-container busy cores against the
passes' medians, and four checks (objective where the stack met it, room for the client network,
p95 within criterion 2's tolerance, busy cores within 25% or 0.1 cores), each None where it cannot
be made. Campaign runs check their model right after predicting and log what it contradicts. The
validation page shows each latest run's checks. ADR-0125 (proposed).

**Acceptance criteria.**

| Criterion | Status |
| --- | --- |
| Every calibration rate simulated, not only the top pass | met: 95 kept runs' staircases |
| p50, p95 and busy-core residuals computed and reported | met: per rate in each file; the page's block |
| Saturation at a rate the stack served is flagged | met: the objective check; python-wide flagged through its CPU and median (its stack missed the objective at its own top pass) |
| `residualMs` acted on | met: the client-network check, on the page and logged by every campaign run before measuring |
| Regression tests of inconsistent calibrations | met: `CalibrationCheckTests` (objective, network, p95, cores, unmade checks) |
| No prediction, input or recorded file changes | met: `CommittedBaselinesTests`, `CommittedComparisonsTests` and `ReportParityTests` unchanged |

**Results.** Consistent with its calibration: go-pool only. Slower than the stack at the top pass
before the client network: 13 of 14 (+7% to +68%; python-wide saturated). chain's p95 at its top
pass is 0.23 of the measured. python-wide's PostgreSQL 0.72 busy cores against 0.39 measured at its
top pass. The simulator is unchanged.

**Risks and limits.** The check of a kept run runs on today's engine, not the one that predicted
it. Runs before protocol v6 have no CPU check; runs before v5 no file.

**Landed** on 3 Dec 2026 as `677e6314` ([#54](https://github.com/dante0747/archsim/pull/54)), its
tree identical to the head CI tested. The 95 check files were written before that commit existed;
the pull request that follows it stamps them with it (only `at`, `commit`, `harnessHash` and
`dirty` change), as `f0e61400` did for the baselines.

## P2: evaluation criteria beyond the knee

**Finding.** The knee error and criterion 2 say where the model's latency bends, not why.
java-mixed's and go-mixed's predicted knees are within 2% of the measured ones while the model's
busiest container is at 99-100% of its CPUs at its knee and the stack's at 56-71%. A model change
that removed the host machine's inflation would read as a regression by every measure the page had.

**Scope.** Three checks of each run's comparison (`MechanismChecks`, package `mechanism`): every
modelled container's busy cores within 25% or 0.1 cores at every step up to both knees; the p95 at
0.5, 0.75 and 0.9 of each side's own knee within criterion 2's tolerance; and the bottleneck, the
busiest container's share of its CPUs at each side's own knee, CPU-bound from 85%. The validation
page's "How the model reaches its knee" shows each latest run's checks and the counted runs passing
each; the development page counts them for every engine label. ADR-0126 (proposed) fixes the rules
a model change is judged by: no knee regression beyond the seed noise (sign test), no mechanism
regression and a real improvement of what it targets (exact McNemar tests), and the third held-out
set out of sample. Criterion 2 and the knee error are unchanged.

**Acceptance criteria.**

| Criterion | Status |
| --- | --- |
| Per-step CPU of every modelled container compared, not only at the knee | met: the busy-cores check at every step up to both knees |
| Latency compared at equal shares of each side's own knee | met: the shape check at 0.5, 0.75 and 0.9 |
| Absolute-load comparisons kept | met: criterion 2, the knee error and their history unchanged (`ReportParityTests`) |
| Bottleneck identification judged | met: the bottleneck check; it sees only CPU (see risks) |
| Objective acceptance rules for a model change, fixed before it | met: ADR-0126 rules 1-4, with the noise floor measured from the committed seeds |
| No prediction, tier or recorded file changes | met: only the two pages' generated text changes |

**Results.** On the latest runs (engine 1.6.0's predictions) five models reach their knee by the
wrong mechanism (java-mixed, go-mixed, chain, pg-mixed, python-wide: the stack's busiest container
at 56-84% of its CPUs, the model's at 99-100%); java-mixed's and go-mixed's knees are right in
place and wrong in mechanism. kafka's latest run, disturbed and not counted, reads the same, and its
bottleneck agrees in 1 of its 11 counted runs. The model's tail is too thin at nine tenths of each
knee in 11 of 14 latest runs (0.12 to 0.48 of the measured p95), and its busy cores are too high up
to both knees in 8 (+28% to +94%). On the development labels, the host machine model
(`1.6.0-law` to `1.6.0-law-host-refit`) took the busy-cores check from 47 to 33 of 56 counted runs
and the shape from 13 to 9, and the bottleneck from 24 to 31 of 53. An independent script computed
every verdict and count from the committed files first; the pages agree with it exactly. The
simulator is unchanged.

**Risks and limits.** The bottleneck check sees only CPU: a pool and a tail both read as "not
CPU-bound" and agree. It reads only the cpusets a run recorded (10 of the 109 kept runs recorded
none, all from before protocol v5) and leaves out the containers behind kafka's queue, as the
baselines do. 85% is a line, and a stack near it can fall either side between runs; the
counts over the kept runs show it.

**Landed** on 3 Dec 2026 as `e2f00d8f` ([#56](https://github.com/dante0747/archsim/pull/56)), its
tree identical to the head CI tested.

**Landed** the judge on 3 Dec 2026 as `6e629aa4`
([#57](https://github.com/dante0747/archsim/pull/57)).

**The paired judgement** (`judge`, the follow-up pull request) applies ADR-0126's rules to two
engine labels before any model change is made, written from the ADR's definitions alone. Its worked
example is the change already made: the host machine's refit (`1.6.0-law` to
`1.6.0-law-host-refit`, ADR-0095) regresses by rule 2. On the 56 runs both labels count, the busy
cores newly fail in 15 runs and newly pass in 1 (McNemar p = 0.0003) and the shape newly fails in
4 (p = 0.06), while the knee moves no further than chance (24 runs better, 26 worse, 6 within the
noise; median absolute error 16.5% to 16.6%) and the bottleneck agrees in 10 more runs and 3 fewer
(p = 0.046). The host model bought the bottleneck's agreement with the busy cores and gained no
knee: the evidence P4 starts from.

## P3: tail-latency mechanisms

**Finding.** In five of the 14 latest runs (P2) the stack reaches its knee with its busiest
container at 56% to 84% of its CPUs; a CPU queue alone at that load gives a p95 of a few
milliseconds, not the objective's 50. Something else sets the tail, and the model, whose knee is
CPU saturation, has none of it.

**Hypotheses**, each with a measurement that can refute it:

| | Hypothesis | Measured by |
| --- | --- | --- |
| H1 | Garbage-collection or runtime pauses | the service's collections and pause time per repeat (`server.gc`) |
| H2 | Run-queue delay in the VM's scheduler | each container's CPU pressure: the share of time its tasks waited for a CPU (`cpuWaitShare`, `cpuStallShare`) |
| H3 | Runtime or pool contention before the handler | the client's p95 against the service's own handler p95, its own share and each dependency's (`server.timings`, counted from the repeat's reset, so over k6's warm-up as well as its window) |
| H4 | The load generator | k6's time blocked or connecting before sending (`blockedP95`, `connectingP95`), its own busy cores (`k6Cores`) and the share of time its tasks waited for a CPU (`k6CpuWaitShare`) |
| H5 | The testbed (Windows' scheduling of the VM's CPUs, the VM's bridge network) and the service's HTTP stack | the echo ladder: k6 against the health endpoint, which does no work, at the same loads |

**Scope.** First pull request: the instruments in every campaign's repeat and the `tail-check`
command, which measures an experiment's stack at shares of its knee and runs the echo ladder
(`results/investigations/`; [ADR-0127](adr/0127-record-where-a-requests-time-goes-in-every-measured-repeat.md),
proposed). Second: the experiments on java-mixed, go-mixed and pg-mixed, a
check that the instruments perturb nothing, the evidence per hypothesis and the conclusions that
P5 models. The perturbation check: at each of a tail-check's steps, the median of its repeats'
`k6Cores` within 10% of the committed run's at the same offered load (the median of its repeats'
`k6Cores` at each step, linear between steps). A step outside it is reported, and its evidence is
not used for H4.

**The experiments' decision rules, fixed before they run.** This section was merged before the
first `tail-check` of the second pull request ran: every file it writes is dated after the merge,
and its provenance names a commit that contains these rules.

- **What runs.** One `tail-check` of each of the five experiments P2 found reaching their knee by
  another mechanism than the model's (java-mixed, go-mixed, chain, pg-mixed, python-wide), at the
  default shares of each one's latest measured knee, on `main`'s harness. Nothing is tuned on
  them, and no model change is judged by them: they are investigations, not runs.
- **Each step's figures.** The median of its three repeats, with their spread (lowest to highest)
  reported beside it. The echo ladder runs once at each load.
- **Where the rules are judged.** At 0.9 of the knee, where P2 found the model's tail too thin, and
  at the knee. A hypothesis is supported or refuted for an experiment when both points agree. When
  they disagree, it reads as load-dependent, and each point's verdict is reported.

With, at a step:
- P: k6's p95;
- W: k6's `waitingP95`;
- B: k6's `blockedP95`;
- E: the echo ladder's p95 at the same load;
- H: the service's handler p95 (on chain, the gateway's: k6 calls it, and the API behind it is
  one of its dependency calls);
- G: the share of the 25 s its collector paused (`pauseMs` / 25,000);
- M: Node's longest pause (G and M on chain are the gateway's alone: a repeat reads the
  service k6 calls, and the API behind it shows only as the gateway's call to it);
- Q: the share of the window the service's tasks waited for a CPU (on chain, each of its two
  services': H2 is supported when either's is, and refuted when both are);
- Qk: the same share for k6's tasks.

| | Supported when | Refuted when |
| --- | --- | --- |
| H1 pauses | G ≥ 0.05 (enough of the time for a p95 request to meet a pause), or M ≥ P / 2 | G < 0.01, and M < P / 5 where known |
| H2 run queue | Q ≥ 0.10, and higher than at half the knee | Q < 0.02 |
| H3 before the handler | W − H − E ≥ P / 2 | W − H − E ≤ P / 10 |
| H4 load generator | B ≥ P / 10, or Qk ≥ 0.05 | B < P / 50, Qk < 0.01, and k6 under 80% of its CPUs |
| H5 testbed and HTTP stack | E ≥ P / 2 | E ≤ P / 10 |

Anything else is inconclusive, and the page says so.

- **Inside the handler.** When H ≥ P / 2, the tail is inside the handler, and the dependency
  calls' p95s say which part holds it: a dependency (a PostgreSQL call, its pool's wait included)
  or the handler's own work.
- **What p95s cannot do.** p95s do not subtract. W − H − E estimates the time outside the handler,
  and serves for magnitudes, not small differences. The service's timings span k6's warm-up as
  well as its window. Java's and Python's handler timings include the framework's dispatch and
  JSON, measured in a filter; Node's and Go's start at the handler function. "Before the handler"
  covers a little less on Java and Python.
- **The perturbation check comes first** (above). A step outside it is reported, and its evidence
  is not used for H4. A step beyond the committed run's highest load cannot be checked; it is
  reported as unchecked (pg-mixed's at 1.1 of its knee). k6's CPUs are the logical CPUs of its
  cpuset in the experiment's committed run: four for java-mixed, go-mixed and pg-mixed, two for
  chain and python-wide.
- **What P5 models.** The mechanisms supported in at least one experiment. Each comes with the
  part of that experiment's p95 at the knee it accounts for, where the figures give one: E / P
  for H5, (W − H − E) / P for H3, and H / P inside the handler. H1, H2 and H4 come with their
  figures.

**Results (second pull request).** One `tail-check` of each experiment, on `main`'s harness:
pg-mixed at `e2d5f567` (3 Dec 2026, 07:56 UTC), java-mixed, go-mixed, chain and python-wide at
`b21b8e65` (17:57 to 18:46 UTC), every file `dirty: false`. The first attempt refused the four
held-out experiments, spent though they are; #60 fixed that, and pg-mixed's run, made before it,
stands as its one check. Each took 11 to 12 minutes. The files are in
`benchmarks/results/investigations/`. Their environment block names Node.js's image as the
service's whatever the experiment, and records no cpusets (#61 fixes both for later files): the
stacks ran their own services, on the cpusets `compose.yaml` and `stacks.json` declare, the
committed runs' (no `BENCH_CPUS_*` variable was set).

*The perturbation check* (each step's k6 busy cores against the committed run's at the same load):
16 of the 24 steps it can reach are within 10%, 8 are not (pg-mixed at 0.9 and the knee, +24% and
+26%; java-mixed at 0.75 and 0.9, −13% and +14%; chain at 0.5, 0.75 and 0.9, +41%, +14% and +13%;
python-wide at 0.75, +13%); pg-mixed at 1.1 is beyond its committed run's loads. Over the 24, k6's
CPU per request is higher than the committed runs' at 23, by a median of 8%, where the services'
moved by a median of 3% (from −16% to +25%). Across days that is all the evidence gives: the
breakdown's thresholds cost k6 roughly 5% of its CPU, and k6's CPU varies between days by more than
10% at single steps. By the rules, H4's evidence at the 8 steps is not used. By ADR-0127 the check
failed (at pg-mixed's knee, the highest load it reaches there), so the thresholds left the
campaigns' k6 runs: only `tail-check` asks for them now, until their cost is measured head to head.

*The testbed moved.* Near the knee the p95 is steep: a few per cent of capacity moves it by an
order of magnitude, and it does so between repeats of one step (java-mixed at 0.9 of its knee:
25 to 493 ms). Against the committed runs of 23 Nov:
- pg-mixed's service needs 15% to 18% more CPU per request above 0.75 of the knee (PostgreSQL 22%
  to 29% more), so its one CPU fills before the committed knee: today's lies between 3,700 and
  4,440 req/s, within the 2,875 to 4,934 its kept runs have measured;
- java-mixed and go-mixed need the same CPU per request (within a few per cent), yet their p95 at
  0.9 of the knee is 159 and 37 ms against 7.3 and 7.9: the extra time is waiting, not work;
- chain's p95 at its knee is the committed one (50.6 ms against 50.1); python-wide's is near it at
  0.9 of the knee (19 against 16 ms) and higher at the knee (81 against 50).

*Verdicts by the rules* (supported or refuted at both 0.9 of the knee and the knee; otherwise
load-dependent, with each point's verdict):

| | H1 pauses | H2 run queue | H3 before the handler | H4 load generator | H5 testbed and HTTP stack |
| --- | --- | --- | --- | --- | --- |
| pg-mixed | 0.9 refuted, knee inconclusive | inconclusive | 0.9 inconclusive, knee refuted | not used (perturbation) | refuted |
| java-mixed | refuted | **supported** | **supported** | 0.9 not used, knee **supported** | refuted |
| go-mixed | refuted | **supported** | inconclusive | 0.9 inconclusive, knee **supported** | refuted |
| chain | 0.9 inconclusive, knee refuted | inconclusive | 0.9 refuted, knee **supported** | 0.9 not used, knee **supported** | refuted |
| python-wide | refuted | **supported** | 0.9 **supported**, knee refuted | **supported** | 0.9 inconclusive, knee **supported** |

*What the figures say* (medians of three repeats at 0.9 of the knee and at the knee):
- **The run queue (java-mixed, go-mixed, python-wide).** The service's tasks wait for a CPU
  34% and 50% of the window on java-mixed, 24% and 26% on go-mixed, 41% and 53% on python-wide,
  with its busy cores at 61% to 72%, 55% to 57% and 73% to 78% of its CPUs; at half the knee
  they wait 8%, 9% and 13%. On the single-CPU Node.js services (pg-mixed, chain) they wait 2% to
  4% at every load.
- **Before the handler (java-mixed, chain, python-wide; go-mixed just short).** k6's wait less
  the handler's time and the echo's floor is 70% and 55% of the p95 on java-mixed, 45% and 49% on
  go-mixed (the threshold is half), 64% of it at chain's knee and 50% at 0.9 of python-wide's.
  Inside the handler, java-mixed's database calls hold 17 to 50 ms at the p95, which suggests the
  requests wait first for a thread or a connection the database calls keep, the CPU's run queue
  growing with them; the pools' waits are not recorded yet, so that is an inference.
- **Inside the handler (pg-mixed, chain at 0.9).** The time is in the PostgreSQL calls (pg-mixed:
  their p95 60 and 285 ms; the handler's own work 0.01 ms), with the service's one CPU at 87%
  and 99%. One repeat in three at half the knee and at 0.75 has a stall in those calls with
  nothing full (their p95 289 and 30 ms). The repeats record no PostgreSQL-side time, so a stall
  in PostgreSQL cannot yet be told from a wait for a connection or for the event loop.
- **The load generator.** At the knee k6's tasks wait for a CPU 6% to 8% of the window on
  java-mixed, go-mixed and chain, and 19% to 22% on python-wide, where k6 has two CPUs and is
  also blocked before sending (its p95 5 ms of 19 at 0.9, 15 ms of 81 at the knee): part of the
  tail measured there is k6's own.
- **python-wide's HTTP stack.** gunicorn's sync workers take a new connection for every request.
  At the knee k6's time connecting reaches 106 ms (p95) in the echo ladder, whose p95 is 76 ms
  and which drops requests from 2,221 req/s up: the floor there is the connection setup.
- **Pauses** are no mechanism here: at most 1.4% of the time, Node.js's longest 8 to 15 ms.

**Conclusions,** as the rules frame them: each mechanism supported in at least one experiment,
with the part of the p95 at the knee it accounts for where the figures give one.
- **H2, the run queue** (java-mixed, go-mixed, python-wide): at the knee the service's tasks wait
  for a CPU 50%, 26% and 53% of the window, with its busy cores at 72%, 57% and 78% of its CPUs.
- **H3, before the handler** (java-mixed at both loads, chain at its knee, python-wide at 0.9):
  55% of java-mixed's p95 at the knee (70% at 0.9), 64% of chain's, 50% of python-wide's at 0.9;
  go-mixed's 49% falls just short of the half the rule asks.
- **H4, the load generator** (python-wide at both loads; java-mixed, go-mixed and chain at the
  knee): k6's tasks wait for a CPU 6% to 8% of the window, and 19% to 22% on python-wide, where
  k6 is also blocked before sending.
- **H5, the testbed and HTTP stack** (python-wide at its knee): 94% of the p95, the echo's, set by
  a new connection for every request.
- **Inside the handler** (pg-mixed): 94% of the p95 at the knee (84% at 0.9), in the PostgreSQL
  calls.
- **H1, pauses**: supported nowhere.

**What P5 takes from it.**
- **Waiting ahead of the handler grows with load well before the CPUs fill** (H2 and H3
  together): for a CPU, a thread or a connection. A CPU queue alone at that load waits about a
  request's CPU time on average (an estimate for two CPUs at 72% busy: some 0.3 ms on java-mixed
  at its knee); the stacks wait tens of milliseconds. P5 models the threads and pools a request
  waits for before its handler runs, and the CPU's run queue as their threads see it.
- **A server that takes a connection per request** (python-wide's gunicorn sync workers) pays
  its setup in every request: a cost the design can name.
- **pg-mixed's tail is in its database calls.** Before modelling it, each repeat should record
  PostgreSQL's own time (its statements' time and its checkpoints, as calibration passes already
  read them), to split the calls' time into PostgreSQL's and the wait for it, and the pools'
  waits. That instrument comes first in P5.
- **Not for the model:** the load generator's own delay (H4) is the testbed's. It is part of the
  tail measured at the knee of four stacks, and on python-wide large enough (k6 waiting 22% of
  the time, its sends held 15 ms at the p95) to ask how much of its measured knee is the stack's.
  That is P9's case (the load generator on its own machine); until then python-wide's knee is read
  with it.
- **For every check:** a comparison at fixed shares of a knee measured on another day lands in
  another regime when the knee has moved, and near a knee the p95 varies by an order of magnitude
  between repeats. A model change is judged on runs paired within a campaign (ADR-0126), never
  across days.

**Acceptance criteria.**

| Criterion | Status |
| --- | --- |
| Each hypothesis has a measurement that can refute it | met by the instruments above |
| The instruments change no committed figure and every older file still reads | met: new fields only in the repeats and calibration passes measured from now on; the model inputs keep their shape |
| The instruments do not perturb what they measure | not met: the check failed at 8 of the 24 steps it reaches (k6's CPU per request a median 8% above the committed runs', the services' 3%); applied: the breakdown's thresholds left the campaigns, and only `tail-check` asks for them (ADR-0127) |
| Decision rules fixed before the experiments | met: merged (#59, 07:53 UTC) before the first `tail-check` ran (07:56), and not changed after |
| Experiments on the stacks whose knee is not CPU's, with evidence per hypothesis | met: five `tail-check`s, the verdicts above |
| Conclusions name the mechanisms P5 models, with the share of the knee's p95 each explains | met: above, with the instrument P5 needs first (PostgreSQL's own time) |

## H3: a third held-out set

**Finding (the review, high priority).** Both held-out sets are spent for the next model
changes: P2 and P3 read their results, and P4 to P8 change the model with them in view. Without
experiments registered before those changes, their accuracy could be shown only in sample.

**Plan.** The method of the second set (ADR-0090): each experiment tests one claim, and what
would count against the model is written down before it is measured; it differs from an
experiment already measured only in what it tests; it runs on services that exist, and a harness
capability it needs comes first, as a harness change. Two pull requests: bursts in the harness
(ADR-0128, #64), then the registration
([ADR-0129](adr/0129-register-a-third-held-out-set-before-the-model-changes-p4-to-p8.md), #65). A
follow-up records the registering commit's hash, as the second set's did. The set is measured
once P4 to P8 are in, on an engine frozen for it, and each experiment is read against its
neighbour measured in the same campaign, since P3 found the laptop's knees move between days.

**The set.**

| Experiment | One difference from | What it tests; what would count against the model |
| --- | --- | --- |
| java-small-heap | java-mixed: a 256 MiB heap instead of 1 GiB (G1 kept) | Whether the collector's pauses a calibration measures carry to the knee (P5): its knee's error worse than java-mixed's in the same campaign |
| java-narrow | java-mixed: one CPU instead of two | Background CPU on one CPU (P6): a knee well below half java-mixed's, less the background's share |
| go-pool-6 | go-pool: a pool of 6 connections instead of 2 | A pool's knee at another size (P8, validated on go-pool alone): the knee not moving as the pool model predicts |
| pg-read | pg-mixed: reads only | The cost law (ADR-0093), the cost curve P7 replaces, on a mix it was never fitted on, with no write to flush: its knee's error worse than pg-mixed's in the same campaign, or the service's busy cores below the knee failing P2's check |
| pg-bursty | pg-mixed: its traffic in a 5 s square wave at 1.5 and 0.5 times the mean | The queue bursts build (P5): a knee below pg-mixed's by other than what the simulated wave says |

P4 (host contention per part) and P7 (wake-ups in place of the cost curve) change every service's
model, so all five test them. Each run is also judged by P2's mechanism checks: a knee within
its error reached with the wrong part binding, or with the CPUs far from what was measured,
counts against the model. Replicas are not covered: a service of several replicas needs a load
balancer in the stacks, a harness that reads each replica's `/stats` and calibrated model inputs,
which is P10's work.

**Acceptance criteria.**

| Criterion | Status |
| --- | --- |
| The set covers Java's heap and collector, Node.js's CPU that falls with load, Go's pool sizes, bursty traffic, and CPU and replica configurations | met but for replicas: java-small-heap, pg-read, go-pool-6, pg-bursty and java-narrow; replicas left to P10 |
| Each experiment's claim, and what counts against the model, written before it is measured | met: ADR-0129's table |
| Registered and sealed before any model change of P4 to P8, and never tuned on | met: registered in `1410bcab` (#65), before any commit of P4; a campaign refuses them on an unfrozen engine (`SealsTests`), and only their smoke tests have run |
| Each stack runs: the service answers and counts every request | met: five smoke tests passed on Docker on 4 Dec 2026 |
| A bursty experiment's peak checked against k6's limit (ADR-0128) | met: k6 sent pg-bursty's wave at peaks of up to 9,000 req/s, on the CPUs it has on the set's stacks, to an endpoint that does no work, with none dropped; up to the 7,500 req/s peak each burst averaged at most 2.5 of its 4 CPUs, and at 9,000 one averaged 3.2, P3's 80% line ([the check](../benchmarks/results/trials/2026-12-04-k6-burst-check/README.md)); pg-bursty's peaks are expected near 7,400 req/s |
| Each experiment's one difference is pinned by a test, since a smoke test sees neither a heap nor a pool | met: java-small-heap's heap (`ComposeHeapTests`), java-narrow's CPU (`CpusetsTests`), go-pool-6's pool (`ComposePoolTests`), pg-read's mix and pg-bursty's burst (`ExperimentsTests`) |
| The harness builds and simulates their designs, on passes shaped as their calibrations will be | met: `ThirdSetDesignsTests` (each design's CPUs, workers, pool and traffic; a Java or Go service's collections reach its design, java-small-heap's runtime included; pg-read's inputs have no write path; each simulates; pg-bursty's measured step runs its wave) |

## P4 to P10, S1-S5

Each section is written when its pull request opens: the finding revalidated against `main`, its
scope, its acceptance criteria, then its results. The smaller findings:

- S1: recompute the progress of running CPU work when the host's busy count changes.
- S2: CPU scheduling closer to the operating system's (processor sharing) for thread pools.
- S3: lock waits and layered pool holding times in the instant estimate.
- S4: confirm a calibration pass that ends the staircase by a repeat.
- S5: the cost law's extrapolation, unless P7 removes it.
