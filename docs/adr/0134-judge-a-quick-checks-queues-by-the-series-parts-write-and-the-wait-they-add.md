---
status: proposed
date: 2026-12-06
decision-makers: Majid Abarghooei (owner)
---

# 0134. Judge a quick check's queues by the series parts write, and by the wait they add

## Context and Problem Statement

A quick check answers a long run from a 10 s sample when `Stationarity` finds the sample steady
([sampled mode](../simulation-model.md#sampled-mode-opt-in)). One check is that no part's queue is
still growing, but it looked for series named `queueLength` and `backlog`, which no part writes. A
part's queue is `queueMean`. So a service sent 1% more than it serves, for 300 s after a 60 s
warm-up, was answered with a p95 of 755 ms; the whole run's is 2,737 ms.

Reading `queueMean` is not enough. The check calls a series growing when its second half is above
1.2 times its first plus 0.5, and behind a long warm-up the backlog already built dwarfs what a
10 s sample adds. How should a quick check judge whether a queue is still growing?

## Decision Drivers

- A missed growing queue gives a wrong answer; a stable one wrongly flagged only costs the time of
  the whole run.
- The threshold means something the user reads: the wait, not a count of requests.
- A stable queue, small or near capacity, is not flagged at loads where a quick check is useful,
  however long the run.

## Considered Options

- (a) The halves rule on `queueMean` alone
- (b) Carry the queue's trend to the end of the run and judge the level it reaches
- (c) Carry the trend to the end of the run and judge the wait it adds against the p95's drift
- (d) As (c), only once the halves are further apart than a small queue wanders, with a message
  queue's backlog judged once, against its own message age

## Decision Outcome

Chosen option: (d). It finds every part falling behind and leaves stable queues alone.

- Each part's waiting series is judged once: `lag` for a message queue, `queueMean` for any other
  part. `replicas` and `nodes` are judged by their halves.
- A queue also counts as growing when its halves are more than 0.5 apart and
  `rise per second × seconds left ÷ arrivals per second` is above 15% of its p95: the requests'
  p95 for a part's queue, the queue's p95 message age for a backlog. Without arrivals or a message
  age, its halves alone decide.
- `Stationarity.judge` takes the length of the run the sample answers for. Results change only
  for quick checks whose sample is now found growing, so the engine version moves.

Samples of one service flagged, of 5 seeds, with a 10 s / 60 s warm-up, for a 300 s run (option
(d) is the same for 3,600 s):

| Load, of capacity | (a) | (b) | (c) | (d) |
| --- | --- | --- | --- | --- |
| 0.8 and below | 0 / 0 | 5 / 1 at 0.8 | 0 / 0 | 0 / 0 |
| 0.9 to 0.99 | 1-2 / 0-2 | 3 / 2-4 | 3 / 1-4 | 3 / 1-4 |
| 1.01 and 1.02 | 5 / 0 | 5 / 4-5 | 5 / 5 | 5 / 5 |

Review found (c) flagging a message queue 16% busy whose backlog of 0.26 wandered by 0.11
(`search-opensearch-catalog`, 600 s), and parts 60% busy on 3,600 s runs. Under (d) that template
is answered from its sample in all 10 runs at 600 s and 3,600 s.

### Consequences

- Good, because a quick check no longer answers for a run in which a part falls behind.
- Bad, because near a part's capacity about half of samples fall back to the whole run, so the
  quick check is slower there. A 10 s sample's p95 is least sure at that load.
- Neutral: the recorded golden judgements never saw a growing queue. `StationarityDepartures`
  reads them as recorded.

### Confirmation

`SimulatorTests` runs a quick check of a service 1% over capacity behind a 60 s warm-up, whose
halves and p95 agree, and finds it simulated whole. `StationarityTests` covers the floor, the
backlog's own message age and the series judged by their halves alone.
