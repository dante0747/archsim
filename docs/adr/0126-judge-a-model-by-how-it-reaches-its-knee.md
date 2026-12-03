---
status: proposed
date: 2026-12-03
decision-makers: Majid Abarghooei (owner)
---

# 0126. Judge a model by how it reaches its knee

## Context and Problem Statement

The accuracy benchmarks judge a prediction by its knee (the predicted knee's error against the
measured one, and whether the measured knee lies in the predicted range) and by criterion 2 (the
p95 within a factor of 2 or 3 ms at the same loads, at or below the knee). Both say where the
model's latency bends. Neither says why.

The review of 2 Dec 2026 found knees right for the wrong reason. java-mixed's and go-mixed's
predicted knees are within 2% of the measured ones, but at its knee the model's busiest container
is at 99-100% of its CPUs where the stack's is at 56-71%: the stack's knee is set by its tail, the
model's by CPU saturation that the host machine model inflates. The calibration checks
([ADR-0125](0125-check-the-model-against-its-own-calibration.md)) show the same models slower than
their stacks at the top calibration pass. A change that fixed the host model would move those
knees away from the measured ones and read as a regression by every measure the page had.

The accuracy programme ([docs/accuracy-program.md](../accuracy-program.md)) changes the model next.
How should a model change be judged, so that a knee in the right place with the wrong mechanism is
not counted as accurate, and so that the criteria are fixed before the changes they judge?

## Decision Drivers

- The criteria are fixed before the model changes they judge, as
  [ADR-0088](0088-freeze-the-java-engine-by-its-sources-and-fix-the-criteria-before-a-campaign.md)
  fixes a campaign's before it runs.
- Every figure can be recomputed from committed files.
- A check the evidence cannot make is None, never passed.
- No improvement is claimed within the noise.
- The absolute-load comparisons stay: criterion 2 and the knee error keep their meaning and their
  history.

## Considered Options

- (a) Three checks of each run's comparison beside the knee and criterion 2, shown for the latest
  runs and counted over the kept runs and each development label, and fixed acceptance rules for a
  model change, paired by run
- (b) One composite score in place of the knee error
- (c) New tier criteria now
- (d) Judge model changes only on held-out sets

## Decision Outcome

Chosen option: (a), because it shows a compensating error as one, keeps every existing measure, and
gives the next model changes rules written before them.

### The checks

`MechanismChecks` makes three checks of a run's comparison, with the CPUs its `environment.json`
recorded for each container; each is None where the run cannot make it, and a check not made never
passes.

- **Busy cores.** Every modelled container's busy cores within 25% or 0.1 cores of the measured
  ones, whichever is wider (`CoresTolerance`), at every step of the ladder at or below both knees.
  Past either knee the model's CPU reads the knee's error, not the resource model's. None when no
  such step compared a container's busy cores.
- **Shape.** The p95 at 0.5, 0.75 and 0.9 of each side's own knee: the measured curve at the
  measured knee's shares, the model's at the predicted knee's. Each curve runs through the ladder's
  steps and the knee search's; between two steps the logarithm of the p95 is interpolated linearly
  in the load, and there is no curve below the first step or above the last. A share is judged
  when both curves reach it, within criterion 2's tolerance. The check passes when every share
  judged is within, and is None when either knee lies below or above the ladder or no share is
  judged. At the same load a knee in the wrong place makes the latency look wrong too; at equal
  shares the curve's shape is judged apart from where it bends.
- **Bottleneck.** At each side's own knee, each container's busy cores, interpolated linearly
  between the steps around the knee (the ladder's and the knee search's), over the CPUs its
  recorded cpuset gives it. The knee is CPU-bound at the busiest container, the first by name of
  equal shares, when that share is at least 85%, the engine's own line for a hot resource;
  otherwise it came before any container's CPUs were full. The check passes when both sides agree:
  the same container CPU-bound, or none. Containers behind a queue (kafka's consumer and its
  PostgreSQL) are left out, as the baselines leave them out
  ([ADR-0087](0087-compare-the-simulator-with-simple-estimates.md)): no request waits for their
  CPUs. Only the cpusets a run recorded count: `compose.yaml`'s defaults today need not be what a
  run from before protocol v5 had, and an estimate may assume them where a check of mechanism
  should not. None when either knee lies below or above the ladder, when the run recorded no
  cpusets, or when no container has busy cores at either side's knee.

The validation page's "How the model reaches its knee" shows each latest run's checks and how many
of each experiment's counted runs pass each, a disturbed latest run marked as not counted; the
development page shows each engine label's counts over its counted runs. On the latest runs at
engine 1.6.0 the busy cores pass in 3 of 5 held-out experiments and 3 of 9 tuned-on ones, the shape
in 1 and 2, the bottleneck in 4 and 4 (kafka's latest run, disturbed, among those that fail).

### The acceptance rules for a model change

A model change is judged in-sample against the engine label before it, on the kept runs both
labels re-simulate (`resimulate`, the development page) and on the calibration checks of ADR-0125
written again with the changed engine. Every comparison is paired by run, disturbed runs left out.
Before the two labels are compared, the change's pull request names in the tracker what it
targets: one or more of the checks below, the knee, or both.

1. **No knee regression.** A knee error is the predicted knee over the measured one, less one.
   For each run, take its absolute knee error after the change less its absolute knee error
   before. The run improves when that is below -0.02, worsens when it is above 0.02, and is a tie
   otherwise; a run whose knee leaves the ladder (no knee error after, one before) worsens, and one
   whose knee comes onto it improves. With i runs improving and w worsening, the change regresses
   when the exact one-sided sign test gives P(X ≥ w) < 0.05 for X ~ Binomial(i + w, 1/2), ties
   dropped, or when the median absolute knee error over the runs both labels count rises by more
   than 0.02. The constant 0.02 is fixed: it is the simulator's own noise on a knee, the spread
   (highest less lowest, over their median) of the predicted knee across ten seeds, whose median
   over the 42 committed runs that record it is 1.38%, whose 90th percentile is 2.05% and whose
   largest is 5.78%.
2. **No mechanism regression.** For each check (consistent with the calibration, busy cores,
   shape, bottleneck), a check not made counts as not passed. With b runs newly passing and c newly
   failing, the change regresses when the exact one-sided McNemar test gives P(X ≥ c) < 0.05 for
   X ~ Binomial(b + c, 1/2).
3. **A real improvement.** The change improves only when each target it named improves, every one
   by its own test: a check when P(X ≥ b) < 0.05 for X ~ Binomial(b + c, 1/2), the knee when
   P(X ≥ i) < 0.05 for X ~ Binomial(i + w, 1/2). One target that moved among several named is not
   an improvement. A change that meets rules 1 and 2 but not 3 may merge switched off, and is
   switched on only with a change that meets all three.
4. **Out of sample.** The third held-out set is measured with the changes frozen and reported
   against every check above. Its results never tune the model.

Wherever the programme reports a result (the tracker, the validation page's findings, its pull
requests and its final report), a knee within the predicted range whose busy-cores or bottleneck
check fails is described as right in place and wrong in mechanism, never as accurate.

### Consequences

- Good, because a model change that removes a compensating error is no longer read as a
  regression by measures that cannot see mechanism.
- Good, because the rules are written before the first model change they judge, and every input
  to them is committed.
- Good, because the development labels already show the trade-off the review found: from
  `1.6.0-law` to `1.6.0-law-host-refit` the busy cores passed in 47 then 33 of 56 counted runs,
  the shape in 13 then 9, the bottleneck in 24 then 31 of 53.
- Bad, because the bottleneck check sees only CPU: two knees set by different things below the
  line, a pool on one side and the tail on the other, agree. The tail-latency investigation's
  instruments (the programme's P3) can name more.
- Bad, because 85% is a line: a stack at 84% and a model at 100% disagree, a stack at 86% and a
  model at 100% agree. The page shows both shares beside the verdict, and the counts over the kept
  runs show a run near the line.
- Neutral: no tier, criterion, prediction or recorded file changes. The harness's `judge` command
  applies the paired rules to two labels, written from these definitions alone before the first
  model change. Applied to the host machine's refit (`1.6.0-law` to `1.6.0-law-host-refit`), it
  finds a regression: 15 runs' busy cores newly fail and 1 newly passes (p = 0.0003), while the
  knee moves no further than chance (24 runs better, 26 worse).
- Neutral: the consistency with the calibration is judged from the committed
  `calibration-check.json` as the earlier side and the running engine's checks as the later, and
  only when asked (`judge --calibration`), since it simulates every run's staircase. `judge` refuses
  it unless the earlier label's build wrote the committed files and the running build is the later
  label's, and when any of those builds is unknown, so a model change's pull request runs it on its
  built jars after re-simulating its label and before writing the checks again. Without it, the
  verdict says the calibration was not judged.

### Confirmation

`LoadCurveTests`, `StepCoresTests`, `LatencyShapeTests`, `BottleneckTests` and
`MechanismChecksTests` test the checks, and `CpusetsTests` the recorded cpusets;
`KeptMechanismTests`, `MechanismBlockTests` and `DevMechanismTableTests` the pages' reading of
them. `ReportParityTests` keeps both pages equal to
what the committed results give. An independent script computed the same verdicts and counts from
the committed files before the pages were written.

## Pros and Cons of the Options

### (b) One composite score

- Good, because one number is easy to compare across changes.
- Bad, because the weights between knee, shape and mechanism would be chosen with the results in
  view, and one number hides which part moved.

### (c) New tier criteria now

- Good, because the tiers would say what the checks say.
- Bad, because tier criteria are fixed before a campaign and judged by the owner, and every
  experiment already fails criterion 3b: a new criterion changes no tier today.

### (d) Only held-out sets

- Good, because nothing tuned on is judged.
- Bad, because a held-out set is spent once and takes days to measure: model changes need a check
  that runs on every change, and the held-out set confirms the ones that pass it.
