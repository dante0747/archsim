---
status: proposed
date: 2026-11-28
decision-makers: Majid Abarghooei (owner)
---

# 0118. Bill what a queue carries for the messages it accepts

## Context and Problem Statement

The monthly cost bills each part for what it handles at the base load: its rate measured in the
run's time buckets at the base load, scaled to it, so fan-out, cache misses and retries are kept
([ADR-0074](0074-bill-the-peak-for-the-hours-a-month-it-lasts.md)). A queue decouples its
consumers from that load. After a burst, the consumers drain the backlog at full speed in the
buckets at the base load that follow; while the queue is down, they have fewer messages to
deliver there; while a part they call hangs, they deliver hardly any. Each of these moved the bill
of the parts a queue carries calls to, though none of them is what the base load costs.

Simulated as it ships, the "Async order pipeline with Kafka" template, whose burst leaves a
backlog that drains at the base load, billed its e-mail API for 55.1 calls a second, $14,492 a
month, where the base load's 400 requests a second send it 40 orders. A 10-second outage of its
topic during the burst, which lost orders, made the same design $3,867 a month cheaper. The
notification template billed its SMS provider for 7.8 calls a second where the base load sends 3.

How should the cost count the calls a queue carries at a load?

## Decision Drivers

- A part a queue carries calls to is billed for what the load sends it, not for how a burst or a
  fault left the queue.
- A fault of the queue itself never moves the bill, and nor does a publish the queue refuses.
- The calls each message makes are kept, retries and redeliveries included, as they are for every
  other part.
- The rule follows from what a queue conserves, not from a threshold tuned to the run's buckets.

## Considered Options

- Bill each message's calls over the whole run, for each message the queue accepts at the load
- Measure a queue's calls in the buckets at the load in which the queue kept up
- Bill a queue's calls from the static estimate of the load

## Decision Outcome

Chosen option: "bill each message's calls over the whole run, for each message the queue accepts
at the load", because every message a queue accepts makes its calls whenever its consumers get to
it: over the whole run, the calls a link out of the queue made, divided by the messages the queue
processed, are what a message costs, wherever a backlog or a fault put those calls in time. The
other options either mistake a queue that is down for one that keeps up, or leave out what the run
measured.

A link that leaves a queue makes, at a load, the calls it made over the whole run, warm-up and
drain included, for each message the queue processed (those it acknowledged, less those it
dropped and those it still held at the end), times the messages the queue accepts at that load:
the publishes it received in the load's buckets, less those it refused or dropped, counted when
they arrived, in the buckets in which no fault of the design acted on the queue. Its own outage
so neither lowers them nor adds its publishers' retries, and the publishes a publish limit or a
full backlog refuses are not billed to its consumers. A part's rate at the load is its measured
rate there, scaled by its links' calls so counted over those measured, and the calls of its own
links follow its rate. The correction so passes through every part behind a queue and through
every queue of a chain; a part called both directly and through a queue keeps its direct calls as
measured, and a part no queue feeds keeps its measured rate exactly. A queue whose consumers
cannot keep up with the messages it accepts at a load (their capacity, counted from the consumers
alone by [ADR-0117](0117-count-a-queues-holding-time-from-its-consumers-alone.md), below those
messages) works flat out at that load: its links' calls stand as measured there. The rule holds
at every load the cost bills.

Simulated as they ship, the eight templates with a queue now bill each queue's consumers, and
the parts only they call, within 2% of the messages the queue accepts at the base load, the
difference their own retries, where they had billed up to 2.8 times that: the Kafka template's
e-mail API for 40.4 calls a second ($10,623 a month) against its topic's 40.0 orders, and the
notification template's SMS provider for 3.1 against its queue's 3.0. The topic's outage moves the
e-mail API's bill by 0.3%. The engine moves to 1.6.3; the report keeps its fields and its version.

### Consequences

- Good, because a burst's backlog and the queue's own outage no longer move the bill, in either
  direction, and the publishes a queue refuses are not billed to its consumers: the notification
  template with its e-mail queue an SQS FIFO queue limited to 8 publishes a second bills its e-mail
  API for 8.3 calls a second, what its consumers make, where counting every publish attempt
  would bill 29.4.
- Good, because each message's calls, retries and redeliveries included, stay in the bill.
- Bad, because the redeliveries and retries a burst or a fault forces are shared over all the
  run's messages, so a run that forces many bills its base load for its share of them: the
  notification template's recorded run with its SMS provider down bills 6.2 calls a second for
  the base load's 2.8 texts (the frozen engine billed 20.9).
- Neutral, because a fault elsewhere changes the messages a queue accepts, and with them its
  consumers' bill, as a fault changes what reaches any part: with the notification template's
  e-mail queue down for 30 seconds, its callers' retries publish each push again and its API stops
  before it publishes the text, so pushes are billed at 17.1 a second instead of 12.1 and texts at
  2.5 instead of 3.1, while e-mails stay at 12.1.
- Neutral, because a part that measured nothing at the load, stalled behind a part that hangs,
  calls on for each request as it did over the whole run.
- Neutral, because what a request holds is measured as before: a function's duration in all the
  load's buckets, a backlog's drain included, and the replicas a request keeps busy over the run's
  window. Only the rates change.
- Neutral, because the frozen engine's recorded costs of designs with a queue depart in the lines
  a queue carries: they are listed with what the Java says, and read as Python's.

### Confirmation

`QueueCarriageTests` specifies the rule on synthetic runs: a backlog drained at the load, a queue
down there with a publisher that retries, a publish limit below the load, consumers that cannot
keep up, redeliveries, messages dropped and still held, a part called both directly and through a
queue, a chain of queues, two queues feeding one part, a worker stalled at the load, a part no
queue feeds, which keeps its measured rate exactly, and a cycle refused. Billing the calls as
measured fails all but the tests of consumers that cannot keep up and of a part no queue feeds;
counting every publish the queue received fails those of the outage, the publish limit and the
dropped messages. `MonthlyCostTests` bills a queue at both loads of a month: the base load's
messages, and the peak as measured where the consumers cannot keep up with it.

`QueueBillingTests` simulates two templates. The Kafka template's e-mail API is billed within 5%
of the base load's 40 orders a second, and an outage of its topic moves that bill by less than 5%,
whether it falls in the burst or at the base load. The notification template's SMS provider is
billed within 5% of the base load's 3 messages a second. All four failed before: the e-mail API
was billed for 55.1 calls a second, the outage in the burst made it $3,867 a month cheaper and the
one at the base load $1,728 (11.9%), and SMS was billed for 7.8 calls a second.

The sizing audit's hand calculation of every per-request line counts what a queue carries by the
same rule. The golden costs and recorded designs that depart are listed in `GoldenDepartures` and
`QueueCarriedCosts`.

## Pros and Cons of the Options

### Measure a queue's calls in the buckets at the load in which the queue kept up

A queue keeps up in a bucket where it holds no more than a second of what it receives.

- Good, because those buckets show the load with nothing left over from a burst.
- Bad, because a queue that is down holds nothing and counts the publishes it refuses among its
  arrivals, so it looks as if it kept up while its consumers deliver nothing, and the bill falls.
- Bad, because the threshold is tuned to the run's buckets: a bucket at the start of an overload
  passes before its backlog builds, and consumers that poll keep a standing backlog.
- Bad, because a part fed through two queues needs both to have kept up in the same buckets,
  which can leave too few to stand for the load.

### Bill a queue's calls from the static estimate of the load

- Good, because no backlog or fault can move it.
- Bad, because the static estimate leaves out what the run measures: cache misses, retries and
  fan-out that depends on outcomes.

## More Information

- [ADR-0074](0074-bill-the-peak-for-the-hours-a-month-it-lasts.md), which bills each part at
  the base load and at the peak from the run's buckets at each.
- [ADR-0117](0117-count-a-queues-holding-time-from-its-consumers-alone.md), which counts a
  queue's capacity from its consumers alone.
