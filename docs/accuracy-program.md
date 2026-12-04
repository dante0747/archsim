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
| P5 | The tail mechanisms P3 finds, in the model | H3, P3, P4 | P5a's instrument (ADR-0131) and P5b's rules and evidence merged; P5c's prototype of P8's mechanism brought no stack's median knee error closer by more than a point; its second instrument (ADR-0132), P5d's rules, the `cpuWaitShare` correction and P5d's evidence merged: no step refuted that the threads wait for a CPU more than a plain queue, and in the judged repeats the wait per request was at most 5.9% of the p95; P5e's first step, the model's own CPU queue on request (ADR-0133), merged; P5e-b's rules in review | `feat/postgres-time-per-repeat`, `docs/p5b-rules`, `docs/p5b-evidence`, `feat/thread-waits-per-repeat`, `docs/p5d-rules`, `docs/cpu-pressure-share`, `docs/p5d-evidence`, `feat/model-cpu-queue`, `feat/model-cpu-waits-comparison` | [#69](https://github.com/dante0747/archsim/pull/69), [#70](https://github.com/dante0747/archsim/pull/70), [#71](https://github.com/dante0747/archsim/pull/71), [#72](https://github.com/dante0747/archsim/pull/72), [#73](https://github.com/dante0747/archsim/pull/73), [#74](https://github.com/dante0747/archsim/pull/74), [#75](https://github.com/dante0747/archsim/pull/75), [#76](https://github.com/dante0747/archsim/pull/76), [#77](https://github.com/dante0747/archsim/pull/77) | `2421a2ac`, `6e89b4f1`, `5ac6d0fc`, `c5e16b4b`, `650bd617`, `1254e62e`, `4a9f3d74`, `b0bb86f7` |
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

## P4: host contention fitted per part

**Finding (the review, high priority), revalidated on the kept runs.** The designs run on
the laptop's host machine fitted on a V8 probe (ADR-0095): every part's CPU slows as the
machine's busy threads rise, at a sibling speed of 0.47 and an all-core clock of 0.805, and the
inputs are scaled up by the same speed at the top calibration pass. The parts' own counters show
no such slowdown. The latest runs, each part's CPU per request (its container's busy cores over
the throughput) at the highest measured step below both knees over its value at the step nearest
a quarter of the knee, against the model's busy cores at the highest ladder step below both knees
over the measured:

| Experiment | Own CPU per request: service, PostgreSQL | Model's busy cores over measured: service, PostgreSQL |
| --- | --- | --- |
| java-mixed | 1.02, 1.03 | 1.43, 1.62 |
| go-mixed | 0.82, 1.06 | 1.49, 1.33 |
| python-wide | 1.09, 1.00 | 1.67, 1.94 |
| python-mixed | 1.16, 0.93 | 1.00, 1.04 |
| python-cores | 1.07, 0.87 | 1.05, 1.20 |
| chain | 0.78 (gateway), 0.93 | 1.13 (gateway), 1.20 |
| pg-mixed | 0.75, 0.85 | 1.58, 1.43 |
| cache-ttl | 0.67, 0.60 (Redis 0.63) | 1.21, 1.43 (Redis 1.57) |
| cache-miss | 0.63, 0.80 (Redis 0.55) | 1.14, 1.31 (Redis 1.65) |
| cache-aside | 0.66, 0.54 (Redis 0.59) | 1.11, 1.28 (Redis 1.57) |
| kafka | 0.63 (producer), 0.61 (consumer 0.24) | 1.28 (producer), 1.20 |
| go-pool | 0.79, 0.88 | 1.12, 1.04 |
| pg-hot-row | 0.89, 1.17 | 0.92, 0.83 |
| java-hot-row | 0.73, 0.85 | 0.98, 0.72 |

On the busiest stacks the machine's busy threads rise from about 1 to 4 across those steps (to
0.9-1.0 on the hot rows, 1.6 on go-pool). Only the Python services' own cost rises with them (7%
to 16%). pg-hot-row's PostgreSQL rises too (1.17), with the machine at 0.9 busy cores, where the
hot row's lock sets the cost.

**What replaces the penalty.** Every kept run was re-simulated in-sample at #67's head
`8235cd01`, with nothing uncommitted (`main` has its tree at `028cafcb`; the engine and the
harness are those of `aa60a0b6`). It ran once on today's model (`resimulate --label 1.6.4-host`)
and once without the host (`BENCH_HOST=off`, `1.6.4-law`), the designs otherwise the same, and
was judged by ADR-0126's rules
(`judge --before 1.6.4-host --after 1.6.4-law --calibration`, 97 runs paired, 10 disturbed left
out):

| Check | Runs newly passing, newly failing | One-sided p, worse and better | Counted runs passing, with and without the host |
| --- | --- | --- | --- |
| Busy cores at every step up to both knees | 34, 1 | 1, 1.05e-9 | 51 of 97, 84 of 97 |
| p95's shape at shares of each knee | 5, 1 | 0.98, 0.11 | 18 of 97, 22 of 88 |
| Bottleneck at both knees | 3, 10 | 0.046, 0.99 | 54 of 94, 47 of 85 |
| Knee (better, worse, ties) | 38, 44, 15 | 0.29, 0.78 | median absolute error 15.1% and 12.9%, over the 88 runs on the ladder |

The verdict is "regresses (bottleneck): it does not merge as it is".
- **The consistency check** (0 newly passing, 0 newly failing) cannot show anything for this switch.
  It simulates each calibration's recorded inputs, host included, with the same build on both
  sides.
- **Nine runs leave the ladder.** Without the host their predicted knee lies above every measured
  step: java-mixed's, go-mixed's and python-wide's protocol-v7 runs, +25% to +81% at the knee the
  simulation searched. They count in the sign test, as worse.
- **The medians leave those nine out.** That holds for the judge's (over the 88 runs both labels
  place on the ladder) and for the development page's "13% over 88 counted runs" and "8% over the
  latest run it checked of each experiment". Counted at their searched knees, the page's 97 counted
  runs give a median of about 15% with the host and 16% without: on all the runs the knee gets no
  better.

The latest runs' knees without the host: java-mixed
+57%, go-mixed +81%, chain +45%, python-wide +30%, python-mixed +22%, go-pool +16%, cache-aside
+15%, Kafka +14%, python-cores +9%, cache-miss +7%, cache-ttl and pg-hot-row +5%, java-hot-row
-2%, pg-mixed -22% (its staircase ended early).

**Decision ([ADR-0130](adr/0130-count-each-parts-cpu-from-its-own-counters-and-drop-the-probes-host-penalty-with-the-tail-model.md), proposed).**
- **Each part's CPU comes from its own counters.** Its contention is already in its measured
  cost: the cost law (ADR-0093) for the service, the top pass for the others. No part needs a
  contention term of its own to pass the busy-cores check. Without the host, at the steps up to
  each latest run's measured knee, the Python services' model CPU is at 0.95-0.98 of measured and
  java-mixed's service at 0.91. Residuals remain:
  - PostgreSQL falls behind as the machine fills on the two busiest stacks: go-mixed's from 0.94
    of measured at half the knee to 0.83-0.85 just below it, java-mixed's at 0.89-0.94.
  - Redis runs ahead past the top calibration pass, to 1.34-1.51 just below the cache stacks'
    knees, since its own cost keeps falling.
  - pg-mixed's service stays 1.20-1.44 high, since its staircase ended at 743 req/s.

  The top pass sits at 0.69-0.70 of the knee on java-mixed and go-mixed and 0.51-0.58 on the
  cache stacks, so each part's cost up to the knee is extrapolated. A cost law per part
  (PostgreSQL's, Redis's), or a contention term for PostgreSQL, is left for after P5.
- **The switch waits for P5.** Removing the penalty alone removes what brought the knees down: the
  model then saturates only when a part's CPUs fill. The measured knees come with the busiest
  container at 56% (go-mixed) to 94% (python-cores, cache-miss) of its CPUs. On the hot rows and
  go-pool it is at 17% to 25%, where a lock or a pool sets the knee. The default stays on the host
  until P5 models the tail, and P5's
  change is judged against `1.6.4-host` with the designs off it.
- **What P5 takes from it.** Its targets are the bottleneck check and the knee, which without the
  host comes late wherever the tail sets it. The busy cores must stay where `1.6.4-law` has them,
  84 of 97 runs.

**Scripts.** The two tables come from the kept runs: each part's own CPU per request from each
latest run's `measured.json` (container busy cores over throughput), the model's busy cores from
its `comparison.json`, and the rest from `judge` and `report --dev` on the two labels.

**Acceptance criteria.**

| Criterion | Status |
| --- | --- |
| The finding revalidated on the kept runs, part by part | met: the first table |
| The penalty's replacement fitted per part from its own CPU per request under load | met: each part's own counters already hold its contention, and no part needs a term of its own to pass the busy-cores check. PostgreSQL's shortfall on the busiest stacks and Redis's falling cost are left for a cost law per part (ADR-0130) |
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
   PostgreSQL's own time in every measured repeat: each kind of statement's calls and executor
   time, the WAL, the commits and each kind of process's CPU, read before k6 starts and after its
   run. It needs no service change: ADR-0129 keeps the images as registered until the third
   held-out set is measured.
2. **P5b, evidence.** `tail-check` on the stacks P3 checked, with the instrument. Which waits make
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

P5b's rules and results below were written before this plan: where they say P5c, the model, they
mean what is now P5e.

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

**P5b's decision rules, fixed before its checks run.** This part was merged before the first of
P5b's `tail-check`s ran: every file they write is dated after the merge, and its provenance names
a commit that contains these rules.

- **What runs.** One `tail-check` of each of P3's five experiments (pg-mixed, java-mixed,
  go-mixed, chain, python-wide), at the default shares of each one's latest measured knee, on
  `main`'s harness with ADR-0131's instrument, and with `--no-breakdown`. Its steps are then
  measured as a campaign measures them, since the breakdown cost k6 CPU in P3. These are
  investigations: nothing is tuned on them, and no model change is judged by them.
- **Each step's figures.** The median of its three repeats, with their spread (lowest to highest)
  beside it.
- **Where the rules are judged.** At 0.9 of the knee and at the knee, as P3's were. A hypothesis is
  supported or refuted for an experiment when both points agree. When they disagree it reads as
  load-dependent, and each point's verdict is reported.
- **Repeats without PostgreSQL's window.** A step is judged on the repeats that have it (`postgres`).
  With fewer than two, it is not judged.

With, at a step:
- P: k6's p95;
- D and Dmed: the p95 and the median of the service's reads from PostgreSQL (`server.timings`'s
  `db_read`), each timed around the pool's checkout, the query and its result;
- X, σ and Xmax: PostgreSQL's executor time on reads (`postgres.statements`, the `read` kind).
  X is the mean and σ the standard deviation. Where several entries are reads (python-wide's
  driver sends the key as a 2- or a 4-byte integer, which `pg_stat_statements` keeps apart), X is
  their mean weighted by calls, σ comes from their pooled second moments, and Xmax is the largest
  of their longest runs;
- Qp: the share of the window PostgreSQL's tasks waited for a CPU (its container's
  `cpuWaitShare`).

On chain the service k6 calls is the gateway, whose timings hold its call to the API but not the
API's to PostgreSQL. There, H6 is not judged.

| | Hypothesis | Supported when | Refuted when |
| --- | --- | --- | --- |
| H6 | A read's tail is outside PostgreSQL's executor: waiting for a connection, the network, a run queue, or PostgreSQL's own parsing and planning | Xmax ≤ D / 2 (no executor run took longer than half the p95 read), or 4(σ² + X²) ≤ 0.01 D² (at most 1% of reads had a run that long, by Markov's inequality on its square) | never: see below |
| H7 | PostgreSQL's executor slows as the load rises | X ≥ 1.5 times X at half the knee | X ≤ 1.2 times X at half the knee |
| H8 | PostgreSQL's tasks wait for a CPU | Qp ≥ 0.10, and higher than at half the knee | Qp < 0.02 |

Anything else is inconclusive, and the page says so.

- **H6 within each repeat.** Each executor run lies inside its read's timed call, so where H6's
  condition holds every read at or above the p95 spends at least half its time outside the
  executor (under the second condition, at least four in five of the slowest 5%). That argument
  holds within one repeat, its own executor figures against its own reads. So H6 is judged in each
  repeat, and the step takes the verdict of most of its repeats: two of three, or both of two.
- **H6 cannot be refuted from these figures.** A mean, a spread and a longest run bound the
  executor's long runs from above. Nothing in them can show that the tail is inside the executor:
  only each statement's duration could, which ADR-0131 leaves out (its option d). Where H6 is not
  supported it is inconclusive. X / Dmed, the executor's share of a typical read, is reported
  beside it.
- **H7 and H8 together.** X is wall time in the executor, so a backend that loses its CPU in the
  middle of a statement adds the wait to X. With H8 supported at the same point, H7's rise there is
  not read as PostgreSQL's own contention, and P5c counts it once.
- **H8's thresholds are P3's H2's,** carried over unchanged from the service's tasks to
  PostgreSQL's.
- **The executor's time leaves out parsing and planning.** With Node.js's driver (pg-mixed,
  chain), PostgreSQL parses and plans every read: the driver sends each as an unnamed statement,
  where the other three drivers prepare theirs. So the time outside the executor holds
  PostgreSQL's own parse and plan as well as the waits.
- **The reads' part of the tail.** D / P, how much of k6's p95 a read's p95 is, is reported beside
  the verdicts, as are the writes' (`db_write`, the `write` kind), which the rules leave out: a
  tenth of the mix.
- **The same requests.** The service's timings and PostgreSQL's window count the same requests,
  k6's warm-up and its window.
- **What P5c models.** The mechanisms supported in at least one experiment, with their figures:
  - for H6, D − Xmax where Xmax ≤ D / 2. Where only the second condition holds, the figure is "at
    least half of D outside the executor in four in five of the slowest 5%". Dmed − X is a
    magnitude beside it;
  - the rise for H7;
  - Qp for H8.

**P5b's results.** One `tail-check` of each experiment, on `main` at `6e89b4f1`, on 4 Dec 2026:
the first file is dated 12:19:37 UTC and the last was written at 13:20. Every file is
`dirty: false`, and all 75 repeats carry PostgreSQL's window. The files are
`benchmarks/results/investigations/2026-12-04T12-*-tail.json` and
`benchmarks/results/investigations/2026-12-04T13-*-tail.json`. The verdicts come from
`p5b_analysis.py` beside them, which applies the rules as written. It was last changed at
12:16:58 UTC, before the rules merged; nothing in the repository can show that, since it arrives
with the results. Every other figure here comes from `p5b_figures.py`, written after the checks,
which decides nothing.

*Four of the five stacks dropped requests below their committed knees.* k6 dropped requests in at
least one repeat:
- from 0.75 of pg-mixed's knee;
- from 0.9 of java-mixed's and go-mixed's;
- at 0.75 of chain's, in one repeat, though not at 0.9 or at its knee.

It dropped none on python-wide, at any step. A drop means every virtual user k6 holds (at least
a quarter of a second's arrivals) was busy at once: the stack fell behind, or k6 itself did
(P3's H4). In those repeats more was offered than served, so no steady-state queue describes
them. Near a knee the p95 jumps between repeats of one step: pg-mixed's is 23, 311 and 370 ms at
0.9 of its knee, and 24, 24 and 286 ms at its knee. As in P3, the steps describe the stacks, and
nothing is tuned on them.

Against each committed run of 23 Nov, at the same offered load up to the knee, each container's
CPU per request today was:
- java-mixed: its service 17% to 32% higher, PostgreSQL 33% to 40%;
- pg-mixed: its service 2.6% to 35% higher and PostgreSQL 2.0% to 59%, the most at 0.75 and 0.9;
- go-mixed: its service 3.2% to 11% higher, PostgreSQL 11% to 20%;
- chain: its services −4.7% to +6.8%, PostgreSQL 1.6% to 14.5% higher;
- python-wide: its service 2.5% to 13.5% lower, PostgreSQL 1.0% to 10.8% lower.

On 3 Dec P3 found java-mixed's and go-mixed's within a few per cent of the committed runs', so the
testbed's CPU per request can move by a third between days. Only on pg-mixed does that CPU show as
the missing capacity: there its service cost 33% and 35% more per request at 0.75 and 0.9, and at
0.9 its one CPU filled. java-mixed's and go-mixed's CPUs did not fill on average (below), chain's
services' cost moved by 7% or less either way, and python-wide's fell, and it dropped nothing.

*Verdicts by the rules* (both points agreeing; otherwise load-dependent, with each point's
verdict):

| | H6: a read's tail outside the executor | H7: the executor slows with the load | H8: PostgreSQL's tasks wait for a CPU |
| --- | --- | --- | --- |
| pg-mixed | **supported** | 0.9 inconclusive (1.49 times X at half the knee), knee refuted (0.97) | 0.9 **supported** (Qp 0.134, 0.0356 at half the knee), knee inconclusive (0.0694) |
| java-mixed | **supported** | inconclusive (1.29 and 1.25) | **supported** (0.246 and 0.268; 0.0443 at half) |
| go-mixed | **supported** | refuted (1.14 and 1.14) | **supported** (0.150 and 0.189; 0.0453 at half) |
| chain | not judged | refuted (1.07 and 1.04) | inconclusive (0.0533 and 0.0643) |
| python-wide | **supported** | refuted (1.00 and 1.07) | inconclusive (0.0294 and 0.0401) |

H6 held by its first condition (Xmax ≤ D / 2) on pg-mixed at both points and at the knees of
java-mixed and go-mixed. It held by Markov's at 0.9 of go-mixed's knee and on python-wide at both
points, and at 0.9 of java-mixed's knee by one or the other, depending on the repeat.

Beside the verdicts, as the rules ask, at 0.9 of the knee and at the knee, from the step's medians
(chain's gateway times no read):

| | Reads' p95 over k6's (D / P) | Writes' p95 over k6's | The executor's share of a typical read (X / Dmed) |
| --- | --- | --- | --- |
| pg-mixed | 0.965 and 1.36 | 0.972 and 1.38 | 0.000287 and 0.0855 |
| java-mixed | 0.459 and 0.381 | 0.478 and 0.407 | 0.0809 and 0.0779 |
| go-mixed | 0.253 and 0.431 | 0.342 and 0.464 | 0.144 and 0.133 |
| python-wide | 0.133 and 0.0429 | 0.238 and 0.0749 | 0.0848 and 0.0787 |

The service's timings span k6's warm-up as well as its window, so D can exceed P. At 0.9 of
pg-mixed's knee the repeat whose p95 is 22.8 ms has D = 213 ms (D / P 9.32, Dmed 0.325 ms). At
least 5% of its reads took 213 ms or more, mostly in the warm-up: that stall gives the step's
lowest D. In the same step the 370 ms repeat had 182 failed requests.

*Each step's figures,* the median of three repeats with the lowest and highest in brackets (ms;
Qp is a share):

| | P | D | Dmed | X | Xmax | Qp |
| --- | --- | --- | --- | --- | --- | --- |
| pg-mixed, 0.9 | 311 (22.8–370) | 301 (213–338) | 137 (0.325–230) | 0.0392 (0.0282–0.0433) | 13.1 (6.42–26.1) | 0.134 (0.0582–0.153) |
| pg-mixed, knee | 24.4 (24.2–286) | 33.2 (24.8–278) | 0.299 (0.286–0.767) | 0.0256 (0.0250–0.0290) | 11.5 (7.27–11.6) | 0.0694 (0.0645–0.0933) |
| java-mixed, 0.9 | 198 (72.9–274) | 90.7 (23.8–107) | 0.626 (0.426–0.724) | 0.0506 (0.0465–0.0552) | 20.1 (12.6–25.6) | 0.246 (0.187–0.276) |
| java-mixed, knee | 208 (188–279) | 79.1 (57.2–90.2) | 0.631 (0.582–0.671) | 0.0492 (0.0478–0.0496) | 14.9 (14.0–31.8) | 0.268 (0.247–0.272) |
| go-mixed, 0.9 | 41.1 (31.4–105) | 10.4 (9.40–11.5) | 0.241 (0.240–0.249) | 0.0348 (0.0346–0.0356) | 9.07 (8.80–11.8) | 0.150 (0.150–0.157) |
| go-mixed, knee | 75.1 (67.9–142) | 32.4 (26.2–73.2) | 0.263 (0.252–0.290) | 0.0348 (0.0345–0.0387) | 12.2 (4.71–15.2) | 0.189 (0.188–0.207) |
| chain, 0.9 | 13.8 (11.0–18.9) | - | - | 0.0312 (0.0311–0.0313) | 6.24 (5.53–9.29) | 0.0533 (0.0516–0.0538) |
| chain, knee | 28.2 (25.3–50.7) | - | - | 0.0304 (0.0302–0.0321) | 4.38 (2.15–6.35) | 0.0643 (0.0614–0.0772) |
| python-wide, 0.9 | 14.6 (11.3–50.2) | 1.94 (1.57–2.35) | 0.408 (0.405–0.426) | 0.0346 (0.0341–0.0365) | 4.38 (2.12–7.26) | 0.0294 (0.0256–0.0338) |
| python-wide, knee | 55.7 (22.7–85.0) | 2.39 (2.19–2.48) | 0.467 (0.456–0.486) | 0.0368 (0.0366–0.0371) | 4.65 (2.71–5.66) | 0.0401 (0.0336–0.0402) |

At half the knee X is 0.0264, 0.0393, 0.0304, 0.0292 and 0.0345 ms (in the table's order), and
Qp 0.0356, 0.0443, 0.0453, 0.0153 and 0.0142.

*What the rules give P5c,* with their figures, from the medians:
- **H6, in all four stacks where it is judged.** At the reads' p95, D − Xmax is 288 ms at 0.9 of
  pg-mixed's knee and 21.8 ms at its knee, 70.7 and 64.2 ms on java-mixed, and 20.2 ms at
  go-mixed's knee. At 0.9 of go-mixed's knee (D 10.4 ms) and on
  python-wide (D 1.94 and 2.39 ms), only Markov's condition held: at least half of D outside the
  executor in four in five of the slowest 5%. A typical read's time outside it (Dmed − X) is
  0.206 to 0.582 ms, except at 0.9 of pg-mixed's knee (137 ms), where the median read waited too.
  H6's first condition still leaves up to Xmax inside the executor: 11.5 ms of the 33.2 ms p95
  read at pg-mixed's knee.
- **H7 supported in none.** PostgreSQL's mean executor time on a read stays between 0.0256 and
  0.0506 ms at every step of every stack (the step's median). At 0.9 of the knee and at the knee it
  is 0.97 to 1.49 times its value at half the knee. P5c models no slowdown of a statement with the
  load.
- **H8 on java-mixed and go-mixed, and at 0.9 of pg-mixed's knee.** PostgreSQL's tasks wait for a
  CPU 25% and 27% of the window on java-mixed, 15% and 19% on go-mixed, and 13% at 0.9 of
  pg-mixed's knee. PostgreSQL's busy cores there are 1.03 and 1.07, 0.844 and 0.938, and 1.07 of
  its two CPUs: about half of them.

*Beside the rules:* figures chosen after the checks, which decide nothing.
- **How much of the reads' tail is outside PostgreSQL's statements.**
  - **A** is `pg_stat_database`'s `active_time` over the statements the harness keeps from
    `pg_stat_statements` (`PostgresWindow`'s reads, writes and inserts). `active_time` also counts
    what that leaves out, such as BEGIN and a pool's checks. A holds parsing, planning, executing,
    a write's commit and its WAL flush, and any wait while a statement runs. So it overstates a
    read's active time, which is safe for a bound. It is 0.163 to 0.350 ms at every step of every
    stack (the step's median).
  - **F** is `active_time` over the reads' calls, against half the reads' p95 (D / 2). By Markov's
    inequality it bounds the share of reads that were active in PostgreSQL for D / 2 or more.
    Since the slowest 5% of reads took D or more, at least 1 − F / 5% of them spent more than half
    their time outside PostgreSQL's statements.
  - **At 0.9 of the knee and at the knee** that share is, at least (the step's median, the lowest
    repeat in brackets):
    - pg-mixed: 96.3% (96.2%) and 77.6% (70.1%);
    - java-mixed: 82.8% (42.6%) and 81.0% (74.4%);
    - go-mixed: 0.489% (0) and 64.7% (61.0%);
    - python-wide: none, F being 19% to 26%.

    So by the step's median, on pg-mixed and java-mixed and at go-mixed's knee, most of the
    slowest reads spent most of their time outside PostgreSQL's statements. At 0.9 of go-mixed's
    knee and on python-wide the bound says nothing.
  - **What lies outside the statements.** The pool's queue, the service's wait for a CPU (or for
    Node.js's event loop) on either side of the round trip, the network, and a backend's wait to
    be scheduled once a query arrives. `active_time` leaves that last wait out; Qp includes it.
  - **The counters lag.** `pg_stat_database`'s counters reach the view up to a second late at
    either end of a window (`PostgresWindow`): a repeat's commits are 0.955 to 1.03 times its
    statements.
- **One repeat had a stall in PostgreSQL.** It is go-mixed's third repeat at 1.1 of its knee:
  p95 467 ms, 24,967 requests dropped.
  - A was 1.20 ms, against 0.271 and 0.273 in the step's other two repeats.
  - The WAL's mean sync was 3.99 ms, against 1.21 and 1.23.
  - The writes' p95 was 476 ms.
  - PostgreSQL's busy cores were 0.737, against 1.07.

  Its WAL syncs took three times as long. That is above the knee, where the rules judge nothing.
- **The CPU queues, against a plain queue at the same busy cores.** The plain queue is M/M/c:
  independent arrivals, exponential bursts, c servers for the cpuset's CPUs, and the busy cores as
  its load a. Its share of time with more tasks ready than CPUs is Erlang's C times a / c. A
  request whose CPU there is one burst of s waits past t with chance C·e^(−(c−a)t/s). A
  container's `cpuWaitShare` is the share of the window at least one of its tasks waited for a CPU;
  the plain queue gives it as the chance that more tasks are ready than CPUs. (Corrected below: on
  several CPUs the kernel averages each CPU's share, and the ratios change.) The figures below are
  the medians of the repeats, at 0.9 of the knee and at the knee.
  - **java-mixed's service** waited 0.691 and 0.684 of the window, 1.14 and 1.15 times the plain
    queue's share. That queue's p95 wait is 2.64 and 2.32 ms, against reads' p95s (D) of 90.7 and
    79.1 ms.
  - **go-mixed's** waited 0.247 and 0.262, 1.09 and 1.07 times the plain queue's. Its p95 wait is
    0.465 and 0.477 ms, against D of 10.4 and 32.4 ms.
  - **python-wide's** waited 0.299 and 0.383, 1.38 and 1.21 times. Its p95 wait is 1.45 and
    2.19 ms, the size of its reads' p95 (1.94 and 2.39 ms). Its reads are not its tail (D / P 0.133
    and 0.0429).
  - **PostgreSQL's** share is 0.68 to 2.27 times the plain queue's across the five stacks (0.0294
    to 0.268, against 0.0132 to 0.201). That queue's p95 wait is under 0.6 ms.
  - **chain's two Node.js services** each run on one CPU, a one-server queue the kernel's share
    cannot see (Q 0.0232 to 0.0269). At the gateway's 66% and 71% busy, that queue's p95 wait is
    1.79 and 2.14 ms; at the API's 53% and 59%, 0.967 and 1.17 ms. k6's p95 was 13.8 and 28.2 ms.
  - **pg-mixed's service is one event loop on one CPU.** The kernel's share cannot see its queue
    (Q 0.0198 to 0.0279), but its one CPU is a plain one-server queue.
    - At 0.9 of its knee, at 98% busy, that queue waits 14.4 ms on average and 43.7 ms at the
      p95. In the step's fast repeat, at 80% busy, it waits 0.738 and 2.55 ms. The slow repeats
      there are the ones where its CPU filled and k6's throughput fell short of the offered
      4,440 req/s: 4,289 and 4,087.
    - At 0.75 two repeats dropped requests. In the one that did not, at 88% busy, the plain
      queue's p95 wait is 5.93 ms, where k6's p95 was 81.1 ms and the reads' 74.9 ms. Its requests
      waited far longer than a steady queue at that share does. A backlog that long needs a stall,
      or a stretch of lower capacity, to start it, and these figures show none: that repeat's
      longest collector pause was 9.1 ms.
  - **A share is not a wait length.** `cpuWaitShare` does not say how long each task waits. A run
    queue with the same share can hold a few long waits: correlated bursts, a pool releasing many
    waiters at once, a collector's pause.
- **CPU per request between repeats.** Each container's busy cores over k6's throughput, k6's own
  included: the step's slowest repeat against its fastest, in the 15 steps where the slowest
  repeat's p95 is at least twice the fastest's (a line drawn after the checks).
  - **Higher in every container in 8:**
    - pg-mixed at half its knee, 0.75, 0.9 and its knee: 3.1% to 55% more; at 0.9 the service 33%,
      PostgreSQL 55% and k6 47% more. Its other slow repeat at 0.75 (259 ms) cost its service 1.9%
      less, and PostgreSQL and k6 2.1% and 7.2% more;
    - java-mixed at 0.75 and 0.9: 7.6% to 16% more;
    - chain at 0.75 and its knee: 4.0% to 11% more.
  - **Not in 7:**
    - go-mixed at 0.9, its knee and 1.1: from 16% less to 2.3% more;
    - chain at 1.1: −0.3% to +2.4%;
    - python-wide at 0.9, its knee and 1.1, whose p95s differ up to 4.7 times: −2.2% to +2.1%.

  Just under the line, java-mixed at half its knee (1.96 times) is mixed: its service 29% more,
  PostgreSQL and k6 11% less. chain at half its knee (1.95 times) is 14% to 27% more.

  At half of pg-mixed's knee, where k6 dropped nothing and the service's one CPU was about half
  busy, the slow repeat (p95 5.86 ms against 2.22) cost 11% to 19% more in every container.
  Contention inside the stack hardly explains that one, which points to the machine running slower
  for that repeat. Some slow repeats come with every container's CPU per request higher, and many
  do not.

**What P5c takes from it.**
- **No slowdown of PostgreSQL's statements modelled** (H7 supported in none). Where it is
  inconclusive (java-mixed, 0.9 of pg-mixed's knee), the executor's mean on a read rose by
  0.013 ms at most. By the step's median, most of the slowest reads spent most of their time
  outside PostgreSQL's statements on pg-mixed and java-mixed and at go-mixed's knee; at 0.9 of
  go-mixed's knee and on python-wide the bound says nothing. PostgreSQL's CPU queue (H8) is 0.68
  to 2.27 times a plain queue's share at its busy cores (corrected below: 0.967 to 3.79 against
  a plain queue's share counted as the kernel counts it). One repeat above go-mixed's knee had a
  stall in PostgreSQL's WAL.
- **pg-mixed's requests wait for its one CPU.** At 0.9 of its knee its slow repeats are those
  where that CPU filled, on a CPU that cost more per request in those repeats: the model's own
  mechanism, a CPU's queue. At 0.75 they waited far longer than a steady queue at the measured
  share, after something these figures do not show.
- **java-mixed's and go-mixed's tail is not a plain CPU queue's.**
  - At 0.9 of the knee and at the knee, all of java-mixed's repeats and four of go-mixed's six
    dropped requests, with their services' CPUs 76% to 83% and 54% to 58% busy on average over the
    window (1.53 to 1.66 and 1.08 to 1.16 of two, across the repeats). A plain queue at those
    shares almost never holds a thousand requests at once (C·ρ^k at k = 1,000 is below 10^−80),
    where a drop means k6's 1,215 to 1,567 virtual users were all busy.
  - Where nothing was dropped, a plain queue's p95 wait at their busy cores is short beside the
    reads' p95. At 0.75: 1.23 ms against D of 3.59 ms on java-mixed, 0.407 against 2.20 on
    go-mixed. At 0.9 of go-mixed's knee, in the two repeats without drops: under 0.5 ms against
    9.4 and 10.4.

  Two kinds of hypothesis remain, which these figures cannot tell apart:
  - something that holds a request across many short waits: a connection held while its thread
    waits for a CPU, or a thread held while its request waits for a connection;
  - waits longer than a plain queue's: correlated bursts, a pool releasing many waiters at once,
    a collector's pause.

  The engine holds a database connection for PostgreSQL's own time only
  (`Operation.java`), and runs all of a request's CPU before its calls (`Serving.java`). The
  first kind is P8's mechanism: a connection held by its caller from the moment it takes one until
  it has a CPU again after the answer, and the request's CPU in segments around its calls. P5c
  tries it first as a throwaway change to the engine, resimulated in-sample on some of the kept
  runs with the designs off the host, before anything is built for good. If it brings their knees
  and bottlenecks closer to the measured, P5c builds it, judged as the plan says, and P8's row
  narrows to pools per caller replica. If not, P8 keeps it, and P5c turns first to what tells the
  two kinds apart.
- **python-wide's tail is not in its reads; chain's is not judged here.** P3 found
  python-wide's in its connections and in k6. Chain's gateway times no read, so H6 is not judged
  on it. Its one-server queues wait 1 to 2 ms at the p95, against k6's 13.8 and 28.2 ms. P3 found
  its tail inside the gateway's handler at 0.9 of its knee, in its call to the API, which holds
  the API's reads; before the handler at its knee (H3); and partly in k6 (H4). Today the gateway's
  handler p95 is 5.23 ms against k6's 13.8 ms at 0.9 and 8.78 against 28.2 at the knee: its tail
  is now mostly outside the handler at 0.9 too.
- **The services report no pool.** Their images stay as registered until the third held-out set
  is measured (ADR-0129). So P5c models the pools from their configuration and these figures,
  not from a measured pool wait.
- **Repeats differ.** Near a knee a step's p95 varies several-fold between repeats, some with
  every container's CPU per request higher and some without. The model's change is judged on the
  kept runs, paired within a campaign (ADR-0126), as P3 concluded. A controlled testbed is P9's.

**Correction (4 Dec 2026): what `cpuWaitShare` measures.** The description used since P3 is
loose, and P5b's comparison with a plain queue used the wrong share.
- **What it is.** A container's `cpuWaitShare` is cpu.pressure's "some" over the window. The kernel
  tracks "some" on each CPU, true while a task waits on that CPU, and averages it over the cpuset,
  weighted by each CPU's non-idle time (`kernel/sched/psi.c`, whose header documents it).
  - So on c busy CPUs one waiting task counts 1/c. It is not the share of the window in which at
    least one task waited, as P3's H2, P5b's H8 and ADR-0132 described it.
  - On one CPU (the Node.js services: pg-mixed's and chain's two) the two are the same.
  - P5d's review checked it in the VM that runs Docker Desktop's 6.18 kernel. It pinned CPU-bound
    tasks to CPUs and read `/proc/pressure/cpu`, which the kernel averages the same way. With one
    task waiting throughout, by schedstat, the share read 0.99 for 2 tasks on 1 CPU, 0.50 for 3
    on 2, and 0.25 for 5 on 4.
- **The verdicts stand.** P3's H2 and P5b's H8 set thresholds on the figure as measured. Read as
  the share of the window in which at least one task waited, their figures understate it on
  several CPUs. So their supported verdicts are, if anything, conservative, and neither refuted
  anything on a container with several CPUs.
- **P5b's comparison with a plain queue changes.** It held the share against C·a/c, a plain
  queue's chance that more tasks are ready than CPUs. A plain queue whose waiting tasks are spread
  one per CPU reads (1/c)·Σ_{k≥1} min(k, c)·C(1 − ρ)ρ^k instead, with ρ = a/c. Against that, at
  0.9 of the knee and at the knee (`p5b_figures.py`, which now prints both):
  - java-mixed's service: 1.25 and 1.27 (P5b gave 1.14 and 1.15);
  - go-mixed's: 1.41 and 1.35 (1.09 and 1.07);
  - python-wide's: 2.41 and 1.87 (1.38 and 1.21);
  - PostgreSQL: 0.967 to 3.79 (0.68 to 2.27).

  The plain queue's share assumes the waiting tasks spread over the CPUs, all of them busy. Where
  the kernel crowds them onto fewer busy CPUs, only the measured share reads lower. Where a task
  waits on one CPU while another of the cpuset runs none of the container's tasks, the kernel
  weights that other CPU near zero, and the measured share reads higher. So these ratios are not
  bounds either way. (P5d's evidence, #75, amended this paragraph, which first called them, if
  anything, low.)
- **What changes in P5b's reading.** P5b read its ratios as the queues near a plain queue's. With
  the averaged share they are higher:
  - java-mixed's and go-mixed's services' share was 1.25 to 1.41 times a plain queue's;
  - python-wide's about twice;
  - PostgreSQL's up to 3.8 times.

  The share was higher than a plain queue's. Either more of the cpuset's CPUs had a task waiting,
  on average, than in a plain queue (more often, or on more CPUs at once), or the container used
  its CPUs unevenly, which the weighting counts more (amended by #75). The plain queue's waits
  themselves (its mean and p95 waits above) do not change, nor does P5b's point that they are
  short beside the reads' p95. P5d's rules (#73) judge the total wait, and report the share only
  as a hint.

**P5c: a prototype, then a second instrument.**
- **The prototype**
  ([trials/2026-12-04-p5c-prototype](../benchmarks/results/trials/2026-12-04-p5c-prototype/README.md)).
  P8's mechanism, as a throwaway change to the engine at `6e89b4f1`:
  - a connection held by its caller from the moment it takes one until it has a CPU again after
    the answer, in a pool of 10 per link;
  - half of a request's CPU after its calls, fixed before any run as the even split.

  It was resimulated in-sample on the kept runs of java-mixed, go-mixed, pg-mixed and chain, with
  the designs off the host. Each run's knee error, without the host and then under the prototype:
  - java-mixed: +64% to +89%, unchanged;
  - go-mixed: +58% to +73%, unchanged;
  - chain: +25% to +43%, no run moving by more than a point;
  - pg-mixed: −78% to +387%, then −80% to +386%. Its latest run went from −24% to −38%, and the
    others moved by 4 points or less.

  So the first kind of hypothesis, modelled with a plain queue's waits, brought no stack's median
  knee error closer by more than a point. The likely reason, not measured: in the model the waits
  a connection is held across are short below the knee, so a pool of 10 never fills before the CPU
  does. P8 keeps its mechanism.
- **The instrument**
  ([ADR-0132](adr/0132-record-how-long-each-containers-threads-wait-for-a-cpu-in-every-measured-repeat.md),
  proposed).
  - **What it records.** Each modelled container's threads' time on a CPU, time waiting for one,
    and runs, per repeat (`threads`). It reads each thread's `/proc/<pid>/task/<tid>/schedstat`
    inside PostgreSQL's window and outside the measured window.
  - **What it gives.** With the requests the service served over the same span, the wait per
    request. That holds against a plain queue's at the same busy cores, whatever the bursts: in
    M/M/c a request waits C·s/(c − a) however its CPU s is split.
  - **What it cannot see.** A runtime's own queue: Node.js's event loop, Go's goroutines. So it
    speaks for java-mixed's and python-wide's services and for PostgreSQL.

**P5d's decision rules, fixed before its checks run.** This part, with
`benchmarks/results/investigations/p5d_analysis.py` which applies it, was merged before the first
of P5d's `tail-check`s ran. Every file they write is dated after the merge, and its provenance
names a commit that contains these rules.

- **What runs.** One `tail-check` of each of P3's five experiments (pg-mixed, java-mixed,
  go-mixed, chain, python-wide), at the default shares of each one's latest measured knee:
  - on `main`'s harness, with ADR-0131's and ADR-0132's instruments;
  - with `--no-breakdown`.

  These are investigations: nothing is tuned on them, and no model change is judged by them.
- **Where the rules are judged.** At 0.75 and 0.9 of the knee, on the repeats that kept up: k6
  dropped no request and none failed. A plain queue's mean describes a steady state. In P5b's
  checks 13 of the 30 repeats at 0.9 and the knee dropped requests (6 of 15 at 0.9, 7 of 15 at the
  knee), all six of java-mixed's and none of chain's or python-wide's.
- **A repeat is judged for a container only where its readings and its window agree.**
  - The container's CPU per request over the readings (`runMs` over the requests served) is within
    10% of its busy cores over k6's throughput in the window.
  - The service's handler p95, which spans k6's warm-up too, is not above k6's p95.

  Otherwise the warm-up, or the readings' extra seconds, weigh in W and not in M.
- **A step's verdict** is that of most of its judged repeats: two of three, or both of two. With
  fewer than two judged repeats it is not judged.
- **The experiment's verdict.** Where both points are judged and agree, they give the verdict.
  Where they disagree, it reads as load-dependent. A verdict from one point alone holds for that
  load only, and is marked as that point's.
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

Anything else is inconclusive, and the page says so.

- **Why these lines.** A plain queue gives R = 1 on average. R ≤ 1.5 is a queue that waits at most
  half as much again as that, in total; R ≥ 3 one that waits far more, whether more often or for
  longer.
- **The model's own CPU queue is not the plain one.** The designs send evenly spaced arrivals, as
  k6 does (`arrivalProcess: deterministic`, `Designs`). The engine runs a request's CPU as one
  burst before its calls (`Serving`), and queues it first come, first served, on whole cores
  (`Cores`). Evenly spaced arrivals and one burst each make it wait less than a plain queue at
  the same busy cores. So the verdicts place the threads against a plain queue, not against the
  model, and P5e compares W with the model's own CPU wait per request at the same busy cores,
  whatever the verdict.
- **Why the wait per request.** In M/M/c a request waits C·s/(c − a) on average however its CPU
  is split into bursts (ADR-0132), so R needs no count of the bursts. The waits include the
  threads that serve no request (a collector's, a compiler's), as the busy cores do.
- **What a refutation says.** It is a bound at the loads judged, in the repeats that kept up: there
  the threads waited at most 1.5 times a plain queue's in total. It is a bound against a plain
  queue, not against the model's, which waits less. It says nothing of how the waits were spread
  (a mean, not a distribution; ADR-0132), nor of the repeats that fell behind.
- **Reported beside the verdicts,** in every repeat, those not judged included and marked:
  - W, M and R;
  - W against k6's p95 P, and on PostgreSQL against the reads' p95 D where the service times its
    reads;
  - each container's runs per request, wait per run, and threads started and ended;
  - S, a hint at whether the threads waited more often or for longer, not judged: the
    container's `cpuWaitShare` over a plain queue's with its waiting tasks spread one per CPU,
    (1/c)·Σ_{k≥1} min(k, c)·C(1 − ρ)ρ^k with ρ = a/c. The kernel computes cpu.pressure's "some"
    per CPU and averages it over the cpuset, so one waiting task among c busy CPUs counts 1/c.
    Where it crowds waiting tasks onto fewer CPUs, the share reads lower for the same waits;
  - the Node.js and Go services' figures, without a verdict.
- **W against the p95.** Where W ≤ P/40 (D/40 on PostgreSQL where the service times its reads),
  the threads' waits are too small in total to make the p95. If each request carried its own
  threads' waits, Markov's inequality would leave fewer than 5% of requests waiting half the p95
  on them. A thread whose wait delays many requests escapes that bound (Tomcat's poller hands
  every request to a worker), and these figures cannot see it. At a step, W is above P/40 when it
  is in most of its judged repeats, two of three or both of two, and not above it otherwise.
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

**P5d's results.** One `tail-check` of each experiment, on `main` at `650bd617`, on 4 Dec 2026:
the rules merged at 16:29:26 UTC, the first file is dated 16:30:14 and the last was written at
17:34. Every file is `dirty: false`. They are
`benchmarks/results/investigations/2026-12-04T16-*-tail.json` and
`benchmarks/results/investigations/2026-12-04T17-*-tail.json`.
- The verdicts and the threads' figures come from `p5d_analysis.py`, which merged with the rules
  and has not changed since. Its output, every repeat at every step with the figures the rules
  report, is the per-repeat report they ask for.
- It marks every repeat at every step, but the rules judge only at 0.75 and 0.9 of the knee: its
  marks at the other steps are not verdicts.
- k6's p95s, the dropped requests, the comparison with P5b's checks and the CPU per request come
  from the files themselves.

*More repeats fell behind at the knee than in P5b's checks.* k6 dropped requests in 2 of the 15
repeats at 0.75 of the knee, 6 of 15 at 0.9 and 11 of 15 at the knee, against P5b's 3, 6 and 7.
Near a knee a step's p95 still varies several-fold between repeats: java-mixed's at 0.9 of its
knee was 481, 315 and 10.0 ms, the first two falling behind. At 0.9 of pg-mixed's and java-mixed's
knees two of three repeats fell behind, so those steps are not judged.

python-wide ran slower and costlier. In P5b's checks it dropped nothing at any step; here it fell
behind in one repeat at 0.9 and in all three at the knee. Its step's median p95 was 20.0 ms
against 5.56 at 0.75, and 108 against 14.6 at 0.9. It is the only stack whose CPU per request
(busy cores over throughput, the step's median) was higher than four hours earlier at every step,
in each of its containers:
- in its service, 26% at 0.75 and 21% at 0.9 (9% at half the knee);
- in PostgreSQL, 29% and 31% (8%).

At 0.75 and 0.9 the other stacks' CPU per request moved both ways: java-mixed's 7% to 9% lower,
go-mixed's within 2%, pg-mixed's 15% to 41% lower, chain's within 6%. These figures name no
cause.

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
window's (its busy cores over k6's throughput), just outside the rules' 10%.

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

At 0.75 the wait per request was above a fortieth of the p95, the rules' line for waits that could
make it, at four steps: java-mixed's service and PostgreSQL, python-wide's service and go-mixed's
PostgreSQL. In the judged repeats it was at most 5.9% of k6's p95: 1.14 ms against 19.3 ms, on
python-wide's service at 0.75, whose p95 had risen since P5b's checks (above).

*The steps the rules do not judge,* as the script prints them, with no verdict:
- At half the knee no repeat fell behind, and R was 3.58 to 21.3 in every repeat of every judged
  container: the threads waited several times a plain queue's where a plain queue barely waits.
  - python-wide's service waited 0.803 to 0.859 ms per request (R 17.0 to 21.3), 8.05 to 8.59
    fortieths of k6's p95 of about 4 ms: about a fifth of it.
  - java-mixed's service waited 0.214 and 0.366 ms (R 3.58 and 3.85) in the two repeats whose
    readings and window agree. In its first repeat, marked not judged, it waited 1.6 ms (R 6.31),
    with its readings 15% above the window and 177 threads started: the JVM's first repeat.
  - PostgreSQL waited 0.0233 to 0.0809 ms on every stack (R 4.26 to 9.29).
- At the knee and at 1.1 of it, where 24 of the 30 repeats fell behind, R was 0.534 to 7.54. A
  repeat that fell behind is no steady state, so there R is no comparison with a plain queue.

*Beside the verdicts, not judged:*
- **S, a hint at the waits' kind,** was 1.14 to 3.90 in the judged repeats, above 1 in all 26.
  - S above 1 says that, on average, more of the cpuset's CPUs had a task waiting than in a plain
    queue (more often, or on more CPUs at once), or that the container used its CPUs unevenly:
    the kernel weights each CPU by its non-idle time, which raises S then, as PostgreSQL's may at
    0.4 to 0.8 busy cores of its two.
  - In 24 of the 26, S was below R. In those, more tasks waited at once on a CPU than in a plain
    queue that spreads them one per CPU. Bursts do that. So does crowding onto CPUs that all stay
    busy, which adds no wait.
  - A task waiting on one CPU while another CPU of the cpuset runs none of the container's tasks,
    the imbalance P5e must rule out, would raise S at least as much as R. As a hint, then, S points
    to bursts rather than to that imbalance. The rules' description of S gives only the crowding
    case.
  - The two others, with S at or above R, are python-wide's service at 0.9.
- **Runs per request,** in the judged repeats: the threads ran 3.89 to 3.99 times per request in
  java-mixed's service, 4.87 to 7.53 in python-wide's and 1.25 to 1.31 in PostgreSQL. Each run
  waited 0.0901 to 0.12 ms on average in java-mixed's service, 0.145 to 0.278 in python-wide's and
  0.016 to 0.0709 in PostgreSQL. The model runs a request's CPU as one burst.
- **Processes started.** On pg-mixed and chain PostgreSQL started 9 or 10 processes in every
  repeat; on the other three stacks, none in most repeats.
  - pg-mixed's service and chain's API, the one of chain's services that connects, are Node.js's,
    with pools of 10 (`PG_POOL: "10"` in `benchmarks/compose.yaml`).
  - node-postgres closes a connection left idle for 10 s by default (`idleTimeoutMillis`, which
    `benchmarks/service/server.js` does not set).
  - k6 runs for 25 s in each repeat, and the repeats start 36 to 40 s apart. So the pool likely
    closes its connections between repeats, and each warm-up opens them again, a new process each.
- **The Node.js and Go services, without a verdict.** Their requests wait in their runtimes, out of
  the kernel's sight, so their threads' R says nothing about their requests' waits.
  - In every repeat at 0.75 and 0.9, Node.js's threads waited 0.00459 to 0.0511 times a plain
    queue's and ran 0.407 to 1.05 times per request: an event loop serves several requests in a
    run.
  - Go's threads ran 2.61 to 3.98 times per request there. They waited 0.943 to 1.18 times a plain
    queue's in the repeats that kept up, and 1.56 to 1.99 times at half the knee.

**What P5e takes from it,** by the rules. Whatever the verdict, P5e first holds W against the
model's own CPU wait per request at the same busy cores: W is the figure to match. This page
reads that as at every step measured, since half the knee, which the rules do not judge, shows
the largest R.
- **chain's PostgreSQL, and python-wide's at 0.9** (H9 supported, W at most a fortieth of the
  p95): their threads waited about 3 to 4.4 times a plain queue's, but too little in total to move
  the p95 or the knee. P5e leaves them out, unless a thread whose wait delays many requests is
  shown to carry them.
- **java-mixed's PostgreSQL and python-wide's service, at 0.75** (H9 supported, W above a
  fortieth): waits that could make the p95. Before modelling them, P5e rules out the testbed's own
  mechanisms, which a model of the design should not carry:
  - imbalance between the cpuset's CPUs, each with its own run queue;
  - the host taking the VM's CPUs.
- **The rest, inconclusive or not judged:** java-mixed's service; pg-mixed's and go-mixed's
  PostgreSQL; python-wide's service at 0.9; java-mixed's PostgreSQL at 0.9 and python-wide's at
  0.75. No verdict for P5e; their W is still held against the model's queue.
- **Nothing was refuted,** so no rule sends P5e elsewhere yet. The repeats that fell behind are not
  judged, and at 0.9 of pg-mixed's and java-mixed's knees two of three did, leaving those steps
  without a verdict. In those repeats W was higher: java-mixed's service waited 2.33 and 1.18 ms
  per request, against 0.39 in the repeat that kept up. These figures cannot tell whether those
  waits led to the fall or followed it.

**P5e-a: the model's own CPU queue.** By P5d's rules, P5e first holds W against the model's own
CPU wait per request at the same busy cores. The engine queued a part's CPU work for a free
executor, first come, first served, where its handlers outnumber its whole cores (`Cores`), but
recorded no wait. Now it counts the work that finds no executor free, and a run that asks gets it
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
