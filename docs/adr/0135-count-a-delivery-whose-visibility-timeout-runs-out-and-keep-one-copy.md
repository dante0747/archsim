---
status: proposed
date: 2026-12-06
decision-makers: Majid Abarghooei (owner)
---

# 0135. Count a delivery whose visibility timeout runs out, and keep one copy of the message

## Context and Problem Statement

With a visibility timeout (SQS, Pub/Sub), a message still being processed when the timeout runs
out becomes visible again for another consumer. The engine put a copy back in the backlog then,
and put the original back as well when its delivery later failed: one message became two, then
four. The copy also kept the deliveries counted before the one that ran out, so its count never
ran out and a message could be delivered, and processed, without end. A queue with a 1 s timeout,
whose consumer called an API that fails after 2 s, made 528 calls for 109 messages where
`maxDeliveries` 3 allows 327, and reported 22 of 100 measured messages lost where every one was.

How should a delivery that outlives its visibility timeout count?

## Considered Options

- (a) Drop the duplicate only: a delivery that failed after its message reappeared leaves it to
  its copy
- (b) As (a), and count the delivery that ran out among the message's deliveries; a message that
  has had them all is dead-lettered when the last one runs out
- (c) As (b), but decide at the next receive: a consumer that finishes before another takes the
  copy deletes the message, as SQS lets the latest receipt handle do

## Decision Outcome

Chosen option: (b). SQS counts every receive toward `maxReceiveCount` and moves a message past it
to the dead-letter queue; (a) leaves a message whose consumers keep running out circulating until
the run ends. (b) assumes another consumer always takes the copy before the late one finishes,
which holds whenever a consumer is free, and is simpler than (c), which would track receipt
handles.

- When the timeout runs out, the message reappears as one message, its deliveries counting the
  one that ran out, or is dead-lettered when that was its last.
- The consumer still working on it finishes. If its delivery fails, nothing is put back; if it
  succeeds, the message is processed, and its copy is processed again, as at-least-once delivery
  does.
- A dead-lettered message counts as lost
  ([ADR-0084](0084-judge-asynchronous-designs-by-their-messages-too.md)). The engine moves to
  1.6.6; only designs with a visibility timeout change.

### Consequences

- Good, because a message is delivered at most `maxDeliveries` times, as one message.
- Bad, because a queue whose consumers always outlive the timeout and succeed now processes each
  message `maxDeliveries` times and then dead-letters it, so it loses every message where it lost
  none: SQS does the same when a consumer is free for each receive, but a late consumer that
  deletes the message first (option (c)) would keep it.
- Neutral: the recorded run `anSqsQueueRedeliveringSlowMessages` departs on purpose
  (`departed-runs.json`).

### Confirmation

`RedeliveryTests` runs a consumer that outlives its 1 s timeout, failing and succeeding: 327
deliveries for 109 messages and every measured message lost, both ways. `MessageTests` checks that
a copy counts the delivery that ran out.
