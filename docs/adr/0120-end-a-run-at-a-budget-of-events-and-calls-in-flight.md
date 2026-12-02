---
status: proposed
date: 2026-11-29
decision-makers: Majid Abarghooei (owner)
---

# 0120. End a run at a budget of events and calls in flight

## Context and Problem Statement

A run was bounded by the requests it may generate, checked before it starts, and by its
wall-clock time, checked every 4,096 events (`SimulationLimits`, `WallClock`). Neither bounds the
work one request causes. A design can make the engine process events without end: an autoscaler
told to evaluate every nanosecond (`scaleIntervalS` only has to be above 0) adds a billion events
a simulated second and holds a worker for the whole wall-clock limit. And it can hold memory
without end: calls in flight are bounded only by arrivals times amplification, a callee keeps
working after its caller gives up, and a third-party API has no queue or concurrency limit by
default, so live calls pile up until the heap runs out. Whether such a run finishes also depends
on the machine: the wall clock stops it wherever that machine got to.

How should a run be bounded so that a runaway design stops at a point that does not depend on
the machine, before it holds a worker or a heap for long?

## Decision Drivers

- A run that goes past a counted bound stops at the same simulated point, with the same message,
  on every machine that gets there.
- No template, in any scenario, is refused at its own load.
- The bounds follow from the limits operators already set, so the app, the CLI and the MCP
  server need no new settings.
- A run past a bound fails as a run past its limits fails today (`SimulationLimitException`).

## Considered Options

- Budgets of events and of calls in flight, counted by the engine and checked with the wall
  clock
- A lower wall-clock limit
- Bounds on the design alone: floors for periodic loops, queue and concurrency limits by default

## Decision Outcome

Chosen option: "budgets of events and of calls in flight", because counting is the one bound that
does not depend on the machine, and the two counts bound work without end and live calls without
end.

`SimulationLimits` gains `maxEvents` and `maxInFlight`. The limits an operator sets give them:

- **Events:** 100 for each request the request limit allows, so 200 million at the default of
  2,000,000, and at least a million, room for a run's own timers however few requests its limit
  allows (a breaking-point step capped at 0 requests still runs its chunks). A request to simulate
  counts everything it simulates together, a quick check's sample and the whole run after it, as
  its wall clock does. The 25 templates, in every scenario, take at most 11.1 million events in a
  run (the oversharded search catalog, about 100 for each of its requests) and at most about 108
  for each request (the notification fan-out's SMS-to-everyone scenario, 528,000 events for its
  4,875 requests). None comes near its budget at its own load; a design as heavy for each request
  as that scenario reaches its budget only above 92% of its request limit.
- **Calls in flight:** 200,000 at once, the calls between parts sent and not yet answered,
  including one whose caller gave up. The templates hold at most about 13,000 on average over a
  time bucket (the celebrity scenario of the social feed), and 200,000 live calls fit in the heap
  a worker gives a run: a design piling up 25,000 calls a second against an API that takes 10 s
  stopped at the limit with a 256 MB heap, and ran out of memory at 128 MB, where archsim-app's
  README gives a run 512 MB. The budget bounds live calls, not a queue's backlog: a message that
  joins a backlog ends its publisher's call, so a queue without a backlog limit is bounded by the
  request limit, as before (archsim-app's README measures the heaviest such run).

The simulator checks both where it checks its wall clock, every 4,096 events and after each
chunk, and checks them first. The message says which bound the run passed, how large it was, the
simulated time and what to change: "Simulation exceeded the limit of 200,000,000 events at
simulated time 12.3 s. Reduce RPS, duration, fan-out or model size."

The counts do not depend on the machine; the clock still does. A run reaches its event budget
before its time runs out only on a machine that processes events fast enough: 0.67 million a
second at the engine's defaults (200 million in 300 s), 0.83 million at the hosting kit's
(1,000,000 requests in 120 s) and a million at a sandbox's (200,000 in 20 s). The machine this was
measured on simulates the templates at 1.3 to 2.3 million events a second. An autoscaler told to
evaluate every microsecond ran there at about a million a second, and reached a sandbox's budget
about 19 s into its 20 s. On a slower machine, or one busy with other runs, the clock stops such a
run first, at a different point, as before. Floors on periodic loops, proposed on their own, would
keep that runaway from starting.

### Consequences

- Good, because a run that reaches a budget before its time runs out stops at the same point on
  every machine, and a run that holds more calls than a heap can spare stops before it exhausts
  the heap.
- Good, because nothing new needs configuring: the event budget follows each run's request limit,
  so an operator or a workspace that lowers that lowers it too.
- Neutral, because a run is checked every 4,096 events, so it can pass a budget by up to that
  many events, and by the calls those events start, before it stops.
- Bad, because a design heavier for each request than 100 events, run close to its request limit,
  is now refused where a fast machine finished it within its time; the message says to reduce the
  load or the run's length.
- Bad, because whether a run finishes still depends on the machine below the rates above, and the
  budget of calls in flight leaves a queue's backlog to the request limit and the queue's own
  backlog limit.

### Confirmation

`SimulationLimitsTests` holds the budgets that follow from a request limit, a limit of none and the
largest limit a `long` can multiply included. `RunBudgetTests` lets a simulation exactly at either
budget go on, stops one past either in words that name it, and counts the events an earlier
simulation of the request spent. `SimulatorTests` stops a run past its event limit and one past
its limit of calls in flight at the check after 4,096 events, whatever the clock says, names each
budget for a run past it and its wall clock, and stops a quick check whose sample and whole run
together pass an event limit the whole run keeps within. `SimulationTests` holds the kernel's
count of processed events.

## Pros and Cons of the Options

### A lower wall-clock limit

- Good, because it needs no change but a number.
- Bad, because whether a run finishes still depends on the machine, and a run that holds memory
  can exhaust the heap before its time runs out.

### Bounds on the design alone

- Good, because a design that cannot run away needs no budget, and each bound is visible where
  the design is edited.
- Bad, because every way of running away would need its own bound, and one forgotten leaves a
  worker unprotected; floors for periodic loops are worth having as well, and are decided on
  their own.

## More Information

- [ADR-0108](0108-bound-the-engines-routes-by-slots-per-person-limits-and-a-sandbox-body-cap.md),
  which bounds what the engine's routes take on before a run starts.
- [docs/simulation-model.md](../simulation-model.md#limits), which lists every bound on a run.
- [archsim-app's README](../../archsim-app/README.md), which measures the heap the heaviest runs
  need.
