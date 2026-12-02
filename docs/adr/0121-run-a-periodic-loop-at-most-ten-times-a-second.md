---
status: proposed
date: 2026-11-29
decision-makers: Majid Abarghooei (owner)
---

# 0121. Run a periodic loop at most ten times a second

## Context and Problem Statement

Three parts run a loop on a period the design sets: a service's autoscaler evaluates every
`scaleIntervalS`, a Kubernetes cluster's autoscaler scans every `scanIntervalS`, and a cache that
persists to RDB snapshots every `snapshotIntervalS`. Each interval only had to be above 0. An
autoscaler told to evaluate every nanosecond adds a billion events a simulated second, so one
setting holds a worker until a limit stops the run: the event budget where the machine is fast
enough to reach it first ([ADR-0120](0120-end-a-run-at-a-budget-of-events-and-calls-in-flight.md)),
else the wall clock. No system these parts model runs such a loop that often: the Kubernetes
autoscalers evaluate every 15 s and scan every 10 s by default, and Redis snapshots every minute
or more.

What is the shortest interval a periodic loop may have, and what happens to a saved design that
set one shorter?

## Decision Drivers

- A design cannot make a part's own loop the bulk of a run's work.
- The floor is visible where the design is edited, and a design that breaks it is refused with
  a message that says so, not slowed down without a word.
- A design saved before keeps opening and running, and so do the frozen engine's recorded runs,
  six of which run an autoscaler every 0.5 s to fit its reaction into a short run.

## Considered Options

- A floor of 0.1 s in the schema, with an upgrade that raises a saved design's shorter interval
- A floor of 1 s in the schema, with the same upgrade
- A floor in the engine alone: the schema takes any interval above 0, and the engine runs a
  shorter one at the floor
- No floor: leave it to the event budget

## Decision Outcome

Chosen option: "a floor of 0.1 s in the schema, with an upgrade", because it bounds every loop
where the design is read, shows the floor in the editor and in the JSON Schema, keeps saved
designs, and still takes every interval a recorded run or a template uses.

Schema 1.12 gives `scaleIntervalS`, `scanIntervalS` and `snapshotIntervalS` a minimum of 0.1 s
(`@Ge(0.1)` in place of `@Gt(0)`). A loop then adds at most twenty events a simulated second, about
70,000 an hour, a small share of the budget any run has. A cache runs its snapshot loop on each of
its shards, up to 1,000, so a sharded cache at the floor can add up to 20,000 events a simulated
second; for that, the event budget of ADR-0120 stays the backstop. 0.1 s is a hundred times
shorter than the shortest default these loops have, so it refuses only settings no system uses,
and the frozen engine's recorded runs at 0.5 s keep running as they did. A design at 1.12 with a
shorter interval is refused when it is read ("Input should be greater than or equal to 0.1").

The upgrade from 1.11 (`RaiseIntervalFloors`) raises an interval above 0 and under 0.1 s to 0.1 s,
in a part's settings and in a scenario's override of them, and keeps every other value; the web
app's editor applies the same step when it opens an older design. An interval 1.11 refused, 0 or
less, stays as written, and so stays refused: the upgrade translates what the older schema took,
and does not repair what it refused. It raises a JSON number only: a design ArchSim saved writes
its numbers as numbers. A shorter interval written as text, which 1.11 read as a number and took,
stays as written and is refused, with a message that names it. No template sets an
interval under 0.1 s, so none changes.

### Consequences

- Good, because one setting can no longer hold a worker, and the editor's form and the catalog
  say the floor.
- Good, because a saved design keeps opening and running, its upgrade note saying it moved to
  1.12, and the recorded runs are compared as before.
- Neutral, because the schema moves to 1.12, and the recorded catalog of the frozen engine, which
  took any interval above 0, departs for these three settings.
- Bad, because a design that set an interval under 0.1 s runs differently once upgraded: its loop
  runs ten times a second, and the only trace of the raise is the upgrade's note that the design
  moved to 1.12.
- Bad, because a design written by hand with an interval under 0.1 s given as text, which 1.11 ran,
  is refused once upgraded until it is edited.

### Confirmation

`IntervalFloorsTests` refuses each of the three intervals under 0.1 s, naming it, and takes one of
0.1 s. `RaiseIntervalFloorsTests` raises a 1.11 design's shorter intervals to 0.1 s, in its parts
and its scenario; keeps those of 0.1 s or more, its other settings under 0.1 and a link's override
of an interval; leaves those of 0 or less as written, still refused, and one written as text; and
leaves a current design alone. `UpgradesTests` holds the chain to 1.12 and its note. The web app's
`document.test.ts` holds its editor to the same step, and `SimulationCasesTests` still replays the
recorded runs that set 0.5 s.

## Pros and Cons of the Options

### A floor of 1 s

- Good, because no realistic loop runs more often than once a second.
- Bad, because the upgrade would raise the 0.5 s of six recorded runs, and those runs, the
  evidence that the autoscalers behave as the frozen engine did, would no longer compare.

### A floor in the engine alone

- Good, because no schema change is needed and every saved design stays valid as it is.
- Bad, because the engine would run a design other than the one written, with no sign of it in
  the editor or the document.

### No floor: leave it to the event budget

- Good, because nothing changes.
- Bad, because such a design still holds a worker until a limit stops it, and the run fails where
  a sensible interval would have finished.

## More Information

- [ADR-0120](0120-end-a-run-at-a-budget-of-events-and-calls-in-flight.md), the budgets that
  bound a run whatever its design.
- [ADR-0023](0023-upgrade-chain-on-the-json.md), the upgrade chain this step joins.
- [docs/schema.md](../schema.md#versioning-and-migrations), the schema's versions.
