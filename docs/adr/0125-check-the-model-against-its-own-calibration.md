---
status: proposed
date: 2026-12-03
decision-makers: Majid Abarghooei (owner)
---

# 0125. Check the model against its own calibration

## Context and Problem Statement

Each accuracy benchmark derives its model's inputs from calibration passes at a staircase of
rates, then predicts higher loads ([docs/validation.md](../validation.md), Protocol). The harness's
anchor (`Anchoring`) sets the one input not measured, the client's latency, so that the model's
median at the top pass equals the measured one, and floors it at zero. When the model's median is
already above the measured one with no client network at all, the anchor cannot close the gap: it
records it as `residualMs`, and nothing reads that.

A review of the committed results on 2 Dec 2026 found the gap in every replicate of 13 of the 14
latest calibrations, by 6% to 80%, and python-wide's model saturated at its own top pass (a median
of about 1.45 s, where the stack's was 2.1 ms), which already implied its -25% knee. A model that
disagrees with the passes it was derived from was wrong before any load step was measured, and
nothing said so.

How should the harness find and show where a model contradicts its own calibration, without
changing a prediction or spending a held-out experiment?

## Decision Drivers

- No input, design or prediction changes, so that no held-out experiment is spent on it
  ([ADR-0090](0090-register-a-second-held-out-set-before-the-next-model-change.md)) and no
  recorded file is edited.
- A reader can recompute every figure from the committed files.
- A check the evidence cannot make is shown as not made, never as passed.
- The tier criteria are fixed before a campaign
  ([ADR-0088](0088-freeze-the-java-engine-by-its-sources-and-fix-the-criteria-before-a-campaign.md));
  changing them is a decision of its own.

## Considered Options

- (a) A derived file per kept run, `calibration-check.json`, written by a new command and by each
  campaign run right after its predictions, and shown in a block of the validation page
- (b) Refuse to predict when the model contradicts its calibration
- (c) Add the check to the tier criteria now
- (d) Seal the check with the predictions

## Decision Outcome

Chosen option: (a), because it makes the contradiction visible on every kept run and on every
future run before it is measured, changes no prediction and leaves the criteria as they were fixed.

- **`calibration-check`** (no Docker) simulates each kept run's model again, the calibration's
  inputs as recorded in the design today's harness builds from them, at each rate of the
  calibration staircase over a pass's window (5 s of warm-up and 30 s), on today's engine. It sets
  that beside the median of the passes at each rate (k6's p50, p95 and success rate, and each
  container's busy cores where the passes read them) and writes `calibration-check.json` beside
  the run's comparison, as `baselines` writes `baselines.json`: a file whose figures are today's
  is left as it is. Four checks, each None where the calibration cannot make it (a check not made
  is never shown as passed):
  - the model meets the objective at every rate the stack met it at, judged at those rates only,
    and not made when the stack met it at none;
  - at the top pass, the model's median with no client network (the anchor's own figure) is no
    higher than the measured median, so that the network has room;
  - at every rate the stack met the objective at, the model's p95 is within criterion 2's
    tolerance of the measured one (a factor of two or 3 ms, `P95Tolerance`);
  - every container's busy cores are within 25% of the measured ones or 0.1 cores, whichever is
    wider (`CoresTolerance`), at every rate.

  The model is consistent with its calibration when every check made passes, and not judged
  (None) when no check can be made.
- **Each campaign run** checks its model this way right after its predictions are saved, writes
  `calibration-check.json` into the run's folder and logs what the model contradicts, before the
  first step is measured. The file is not sealed and decides nothing.
- **The page** gains a section, "The model against its own calibration", with a block of each
  latest run's checks. No tier, criterion, range or headline figure changes.
- `baselines` and `calibration-check` share how a derived file is stamped and written
  (`CheckStamp`, `DerivedFiles`); every `baselines.json` is written byte for byte as before.

### Consequences

- Good, because a calibration whose model contradicts it is visible before its run is measured,
  and the anchor's floor no longer hides a model that is too slow.
- Good, because the next model version has a target besides the knee that the current one misses.
- Bad, because the check of a kept run runs on today's engine and today's design builder, not
  the engine that made the prediction; each file records the engine it ran on.
- Bad, because the thresholds are criterion 2's and a tolerance chosen with these results in view,
  like the baselines' rules ([ADR-0087](0087-compare-the-simulator-with-simple-estimates.md)): the
  checks describe the kept runs, they do not predict them.
- Bad, because runs calibrated before protocol v6 read no container's CPU in their passes, and
  runs before protocol v5 kept no staircase: they have no CPU check, or no file.

### Confirmation

`CalibrationCheckTests`, `CheckSummaryTests`, `CalibrationCheckFilesTests`,
`CalibrationCheckCommandTests`, `DerivedFilesTests`, `CheckStampTests`, `CoresToleranceTests`,
`CoresCheckTests`, `P95ToleranceTests` and `ExperimentRunTests` cover the check, its files and the
campaign's; `CalibrationCheckBlockTests` the page's block. `CommittedCalibrationChecksTests` keeps the committed files equal to what today's
harness writes (the latest runs with every build, all of them with the parity tests), and
`ReportParityTests` keeps the page equal to what the committed results give.

## Pros and Cons of the Options

### (b) Refuse to predict when the model contradicts its calibration

- Good, because no prediction would rest on a model known to be wrong.
- Bad, because it changes which runs exist and what a campaign measures, a protocol change that
  must be fixed before a campaign; and 13 of the 14 latest runs would not have been predicted.

### (c) Add the check to the tier criteria now

- Good, because the page's verdict would reflect how the model was derived.
- Bad, because criteria are fixed before a campaign and judged by the owner; with every
  experiment failing criterion 3b already, a new criterion changes no tier today. The criteria a
  model change is judged by are the programme's next step (P2 in
  [docs/accuracy-program.md](../accuracy-program.md)).

### (d) Seal the check with the predictions

- Good, because the check would be proven to predate each measurement, as the predictions are.
- Bad, because it would change `predictions.json`, whose seal the held-out protocol rests on, for
  a figure that decides nothing; the check is written into the run's folder before the first step
  instead, and its file names when it was made.

## More Information

[docs/validation.md](../validation.md#the-model-against-its-own-calibration) shows the checks.
[ADR-0087](0087-compare-the-simulator-with-simple-estimates.md) set the pattern this follows: a
derived file per kept run, written by a command without Docker, shown in a block of the page.
