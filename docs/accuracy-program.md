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

The checks P2 adds (each step's busy cores, the latency curve's shape, the bottleneck) are
measured on this same baseline in its pull request, where they are defined. The engine's own speed
is `./gradlew :archsim-engine:speed`'s, recorded before the first engine change (P4).

## Recommendations

| # | Recommendation | Depends on | Status | Branch | Pull request | Merged as |
| --- | --- | --- | --- | --- | --- | --- |
| P1 | Calibration residuals and consistency checks | - | merged | `feat/calibration-consistency-check` | [#54](https://github.com/dante0747/archsim/pull/54) | `677e6314` |
| P2 | Evaluation criteria beyond the knee: CPU per step, latency shape, bottleneck | P1 | planned | - | - | - |
| P3 | Tail-latency mechanisms: instrumentation, experiments, evidence | P2 | planned | - | - | - |
| H3 | Third held-out set, registered and sealed | P3 | planned | - | - | - |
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

## P2 to P10, S1-S5

Each section is written when its pull request opens: the finding revalidated against `main`, its
scope, its acceptance criteria, then its results. The smaller findings:

- S1: recompute the progress of running CPU work when the host's busy count changes.
- S2: CPU scheduling closer to the operating system's (processor sharing) for thread pools.
- S3: lock waits and layered pool holding times in the instant estimate.
- S4: confirm a calibration pass that ends the staircase by a repeat.
- S5: the cost law's extrapolation, unless P7 removes it.
