---
status: proposed
date: 2026-11-29
decision-makers: Majid Abarghooei (owner)
---

# 0119. One knee: the highest load that meets the objectives

## Context and Problem Statement

"Knee" meant three things:

- In the breaking-point screen, and in the engine's sweep analysis that the CLI and the MCP
  server's `breaking_point` use, the knee was the first step of a sweep whose successful
  throughput fell under 95% of its offered load, or whose p95 jumped, reported at that step's
  offered load. A sweep whose table shows 566 requests a second handled at 575 offered and 572 at
  650 said "saturates around 650 req/s … knee ≈ 650 req/s", while its Calculations gave "Capacity
  from slots 571 req/s": the answer was a grid step, as far from the design's limit as the grid's
  spacing.
- In the CI check, the knee was the heaviest step that met the objectives, also a grid step.
- On /accuracy, the knee is the highest load that still meets the objective, interpolated between
  the last step that meets it and the first that does not.

How should ArchSim define and report a design's knee, once, for the app, the engine and /accuracy?

## Decision Drivers

- One word, one figure: the knee a user reads in the app, in the CI check and on /accuracy is the
  same quantity, worked out the same way.
- The figure is as close to the design's limit as the steps that were run allow, not a grid step.
- The app's and the engine's implementations cannot drift: they are held to shared cases.

## Considered Options

- The knee is /accuracy's: the highest load that meets the objectives, interpolated; where the
  design stops keeping up is its saturation, reported at the throughput it plateaus at
- Keep the knee where the design stops keeping up, and bisect between the last step that keeps up
  and the first that does not, with more runs
- Rename the step where the design stops keeping up, and keep reporting grid steps

## Decision Outcome

Chosen option: "the knee is /accuracy's", because it is the one figure all three places can
share, it is already what /accuracy measures against real systems, and it needs no further runs:
it reads the steps a sweep ran.

The knee is the highest load that meets the objectives, interpolated between the last step that
meets them, with every lighter step, and the first that does not: linear in each objective that
step misses (its p95, its p99, its success rate), at the lowest of those crossings. It lies below
the sweep when its lightest step misses the objectives, and above it when every step meets them.
The CI check (`archsim check --knee`) and the MCP server's `breaking_point` report it, and so
do the breaking-point screen and /accuracy.

Three implementations work it out, each held to another:

- the engine's `Knee`, for a sweep the engine ran: the CI check and `breaking_point`;
- the web app's `sweep.ts`, for the sweep the breaking-point screen runs, held to the cases the
  engine writes for it;
- /accuracy's `Knees.gridKnee`, for a measured or predicted ladder, held to the engine's `Knee`
  on every ladder the experiments measured. It stays as it is, byte for byte, so the published
  accuracy results do not move: it already reads the knee this way, against one p95 and one
  success-rate objective.

Where a design stops keeping up, a step's successful throughput under 95% of its offered load or
its p95 jumping, is its saturation, no longer called a knee. It is reported at its plateau, the
highest successful throughput the sweep reached up to that step: what the design handles once it
is saturated, 572 requests a second for the sweep above rather than the 650 its grid offered.

### Consequences

- Good, because the knee is one figure everywhere, read from the steps that were run, and the
  saturation figure is a throughput the design reached, not a load it was offered.
- Good, because the app's sweep analysis and the engine's are held to cases the engine writes,
  so they cannot drift.
- Neutral, because the CI check's knee is now interpolated between its grid's steps, finer than
  before, and its gate is stricter: a drop of one step is still within the grid's resolution, but
  a knee is no longer a whole number of steps, so a drop between one and two steps can now fail
  the check where it could not before. Its headline names a move of the breaking point only where
  the loads it writes differ, so a fraction of a request a second does not show as a move.
- Bad, because the MCP server's `breaking_point` answer changes shape for its clients: `knee` was
  a step and is now `{rps, bound, met, missed}`, `kneeReason` is gone, and the new `saturation`,
  `{rps, step, reason}`, carries where the design stops keeping up and why. The frozen engine's
  recorded sweeps, checks and answers depart there, and the tests read them by rule
  (`KneeDepartures`, and `KneeTextDepartures` for a check's text). The engine moves to 1.6.4.

### Confirmation

`KneeTests` and `SweepAnalysisTests` specify the knee and the saturation: a knee interpolated in
p95, in p99 and in the success rate, at the lower of two crossings, below and above the sweep, and
ended by the first step that misses; a saturation at the throughput it plateaus at, or where the
latency jumps. The engine writes 14 such cases, with its reading of each, to the web app's
`sweep-cases.json` (`./gradlew :archsim-engine:generate`); `sweep.test.ts` holds the web app's
breaking point to every one, and `GeneratedFileTests` holds the committed file to the engine's
output. One case is the sweep above, with its p95 objective missed at 575 requests a second: its
knee is about 566 and its saturation 572. `OneKneeTests` holds /accuracy's `Knees.gridKnee` to
the engine's `Knee` on every ladder the experiments measured: the same bound, the same steps
either side, the same load to the tenth of a request a second. The frozen engine's recorded
sweeps, checks and MCP answers that depart are read as Python's by `KneeDepartures` (a check's
text by `KneeTextDepartures`), and only where the rule puts the Java's figures: a sweep that
saturates where Python's knee was, at the throughput Python's steps reached up to it, with its
knee from Python's heaviest step within the objectives up to the next; a check whose every knee
lies from Python's up to the grid's next step.

## Pros and Cons of the Options

### Keep the knee where the design stops keeping up, and bisect

- Good, because the knee would close in on the saturation load.
- Bad, because every sweep would need more runs, and "knee" would still mean something else on
  /accuracy.

### Rename the step where the design stops keeping up, and keep reporting grid steps

- Good, because it is the smallest change.
- Bad, because both figures stay grid steps, as far from the design's limit as the grid's spacing.

## More Information

- [ADR-0086](0086-keep-the-load-open-loop-past-the-objective-and-close-in-on-the-measured-knee.md),
  which closes in on the measured knee between the last step that meets the objective and the
  first that does not.
- [ADR-0087](0087-compare-the-simulator-with-simple-estimates.md), whose estimates of the knee
  /accuracy compares with the simulator's.
