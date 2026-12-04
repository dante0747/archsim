---
status: proposed
date: 2026-12-04
decision-makers: Majid Abarghooei (owner)
---

# 0128. Load a step in bursts at its mean rate, and simulate the same bursts

## Context and Problem Statement

Every benchmark step loads its stack at one constant arrival rate (`load.js`'s
`constant-arrival-rate`), and every design simulates that rate evenly spaced
(`arrivalProcess: deterministic`, a constant pattern). Real traffic comes in bursts, and P3 found
the stacks' tails set by waiting that grows ahead of the handler well before the CPUs fill
([docs/accuracy-program.md](../accuracy-program.md), P3): the kind of queue a burst builds and
the following lull drains. The engine already has what bursts need: a trace pattern of up to
2,000 points, linear between them, whose evenly spaced arrivals it places in closed form. But
nothing measures a stack under bursts to check it against.

The third held-out set (H3) is to include an experiment in bursts. How should a step be loaded in
bursts, so that the model can be judged on exactly the bursts the stack received?

## Decision Drivers

- One difference from an existing experiment: the arrivals' shape, not their mean.
- The knee stays the highest load that meets the objective, so a step's rate is its mean.
- k6 stays open-loop through a burst's peak: its virtual users cover the peak's arrivals.
- The design is given the arrivals k6 sends, so that a miss is the model's, not the harness's.
- A calibration measures service time, which bursts would blur: its passes stay constant.
- A sealed experiment's traffic runs before its campaign, though only its smoke test may run.

## Considered Options

- (a) A square wave at the step's mean: a period, and the first half's rate as a factor of the
  mean, the second half keeping the mean. k6 sends it with `ramping-arrival-rate` and 10 ms
  edges; the design simulates it as a trace of the same points.
- (b) Poisson arrivals at the mean rate. k6 has no Poisson executor, so a script would draw the
  gaps, and the burstiness would be the exponential's, not a shape the experiment chooses.
- (c) A recorded production trace replayed, scaled to each step's mean. It is realistic, but one
  trace is one claim among many, and its burstiness changes with the scaling.

## Decision Outcome

Chosen option: (a), because it is the simplest shape that builds and drains a queue on purpose,
and both sides can draw it exactly.

- An experiment may name `burst: {"periodS": 5, "factor": 1.5}` (`Burst`). The period must divide
  k6's 5 s warm-up and 20 s window, so the wave is in phase in both. The factor lies strictly
  between 1 and 2, so the second half sends `2 − factor` times the mean, more than nothing.
- A measured step's traffic carries it (`Traffic.measured`): k6 gets `BURST=5:1.5` and builds the
  wave as `ramping-arrival-rate` stages, rates counted per 100 s so that they keep two decimals.
  Its virtual users cover the first half's rate.
- A smoke test sends the same traffic, so a sealed experiment's wave runs before its campaign.
- Calibration passes, settling, the echo ladder and the machine's checks send constant rates
  (`Traffic.of`).
- A design simulates the wave only at a measured step's window (`Designs.Window.STEP`), as a
  trace of the same points (`Burst.trace`): each half held to 10 ms before its end, then ramped to
  the next. Every other window, a calibration pass's among them, stays constant.
- **The simple estimates provision for the peak** (ADR-0087's bottleneck arithmetic, analytic
  estimate and utilisation extrapolation). A step in bursts meets the objective in a simple
  estimate when its first half's rate, held, would. So each estimate is taken at a constant rate
  and its knee divided by the burst's factor, with the constant knee kept beside it
  (`Baselines.atPeak`). That is the estimate an engineer sizing for a burst would make. The rule
  applies only to experiments in bursts, none of them measured before it, so it moves no run's
  `rulesFixed` date and no run reads as designed after its measurements; a bursty run's `how`
  names it.
- **The predicted range's sensitivities stay at a constant rate.** `Sensitivity` searches knees
  in a 2 s warm-up and an 8 s window, which cannot hold a 5 s period whole: a wave starting on
  its first half would load that window at 7/8 of its mean (3 s at the first half's rate, 5 s at
  the second's). Its sensitivities say how far the knee moves with each input,
  and the range around a bursty knee takes them from the constant knee. No kept run is bursty, so
  the range's fit cannot check that: the third held-out set's range coverage will.

### Consequences

- Good, because the third held-out set can test the model under bursts, on the engine's own
  trace pattern, with no model change.
- Good, because experiments without a burst send and simulate exactly what they did: their k6
  command and their designs are unchanged.
- Bad, because the wave is drawn twice, in Java for the design and in `load.js` for k6. Both
  follow this ADR, and the tests pin the Java side's points. `load.js` has no unit tests: its
  stages were checked by evaluating its `options` with k6's globals stubbed (the periods, the
  rates, their mean), and a Docker smoke test shows k6 accepts them and sends the mean, not the
  wave's shape.
- Bad, because a burst's peak may exceed what k6 was checked at: a bursty experiment's peak, not
  its mean, is checked against k6's limit before it is registered.

### Confirmation

- Tests: `BurstTests` (the wave's rates, its trace, the refused periods, factors and durations),
  `BaselinesTests` (a simple estimate held at the peak) and `CommittedBaselinesTests` (every
  committed run's baselines unchanged), `ExperimentsTests` (the catalog's `burst`), `TrafficTests`
  (measured traffic carries it, calibration traffic does not, the users cover its peak), `K6Tests`
  (`BURST`), `DesignsTests` (a step's trace, a calibration pass's constant rate), `SmokeTests` and
  `MeasurementTests`.
- A smoke test of pg-mixed made bursty on a scratch catalog, on Docker, before this was
  committed (4 Dec 2026): k6 accepted the wave's stages, dropped and failed no request, and the
  service counted every request it sent.

## More Information

- P3's evidence and H3's plan: [docs/accuracy-program.md](../accuracy-program.md).
- The engine's patterns: `archsim-model`'s `TracePattern`, and `EvenSpacing`, which places evenly
  spaced arrivals along any of them.
- Held-out sets: [ADR-0004](0004-prove-accuracy-on-sealed-held-out-experiments.md),
  [ADR-0090](0090-register-a-second-held-out-set-before-the-next-model-change.md).
