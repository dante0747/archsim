---
status: proposed
date: 2026-12-06
decision-makers: Majid Abarghooei (owner)
---

# 0137. Judge a sweep's steps by the objectives a run's verdict judges

## Context and Problem Statement

A run's verdict judges a design with a queue by its availability, counting the messages its
requests lost, and by how old its messages are when processed
([ADR-0084](0084-judge-asynchronous-designs-by-their-messages-too.md)). A sweep judged each step,
and interpolated its knee ([ADR-0119](0119-one-knee-the-highest-load-that-meets-the-objectives.md)),
on its p95, its p99 and its success rate alone, so the breaking point, the CI check's knee and
`breaking_point` ignored both. A queue whose four consumers keep up with 400 messages a second, its
messages to be processed within half a second, had its knee put above a sweep's heaviest step,
800 req/s: publishing stayed fast while the backlog grew.

Which objectives should a sweep's step be judged by?

## Considered Options

- (a) The run verdict's, but its throughput: the same checks, made on the step's figures
- (b) Add the availability and the message age to the sweep's own rule
- (c) Keep the sweep to latency and success, and say so

## Decision Outcome

Chosen option: (a). A step and a run at the same load can no longer disagree, and an objective
added to the verdict reaches the sweep without a second rule to keep in step. (b) repeats the
verdict's rule, which is how the two drifted apart; (c) leaves the knee wrong for every design with
a queue.

- A step of a design with a queue records its lost messages, availability and message age. Without
  a queue they are left out, so its row reads as before.
- A step meets the objectives when it passes each check a run's verdict makes but throughput, as
  the step's load is set. A figure the step lacks still misses its objective: a queue that
  processed no message misses its message age.
- The knee is interpolated on each check the first missed step fails, rising for a latency or an
  age, falling for availability. A share the step lacks reads as no request served, as before.
- The web app's sweep builds on its own verdict's checks the same way, held to the cases the engine
  writes. The engine moves to 1.6.7; only sweeps of designs with a queue change.

### Consequences

- Good, because a design with a queue now breaks where its consumers fall behind or its messages
  are lost.
- Bad, because a queue's knee depends on the step's length, as a run's verdict does on the run's: a
  backlog that grows slowly can stay under the message age objective for a short step.
- Neutral: no recorded sweep has a queue, so none departs.

### Confirmation

`SweepRowTests` and `KneeTests` check each objective a step is judged by and where the knee crosses
it. `BreakingPointTests` sweeps that queue from 200 to 800 req/s and finds its knee between the
steps at 400 and 600. The web app's `sweep.test.ts` runs the engine's cases, four of them with a
queue.
