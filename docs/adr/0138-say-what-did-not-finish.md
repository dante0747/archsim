---
status: proposed
date: 2026-12-06
decision-makers: Majid Abarghooei (owner)
---

# 0138. Say what did not finish

## Context and Problem Statement

Four places answered as if every part of the work had finished when some had not:

- A run whose workload sets a drain shorter than its clients' deadlines ends with measured
  requests still open. They count against its success rate and are left out of its latency
  percentiles, which may lose the slowest requests; the report counted them (`outstanding`) and
  nothing said so.
- A group of seeds with a run that failed gave its finished runs' verdict as the group's:
  "Meets the objectives in 4 of 4 runs" for five seeds.
- A sweep whose heavier steps failed, or were still running, said its heaviest step that completed
  held "with no sign of saturation".
- The kernel let a delay that is not a number through: `after` went on at once and a timeout was
  scheduled at no time, so a figure computed wrong passed for a real one.

What should each say when part of its work has no result?

## Considered Options

For a group of seeds, where most of the choice lies:

- (a) Give no verdict until every run has a result, and say how many have
- (b) As (a) while runs are still going; once the rest failed or were cancelled, give the finished
  runs' verdict and say how many did not finish
- (c) Keep the finished runs' verdict, and only say how many finished

## Decision Outcome

Chosen option: (a). A seed whose run failed has no answer, and it could have been a miss: the
group's verdict speaks for every seed, so it waits for all of them. (b) would answer for seeds it
never saw as soon as the others stopped, and needs each run's status, which the summary's runs do
not carry (a failed run and a running one both have no figures). (c) is what misled.

Each place says what did not finish and answers only for what did:

- A run with measured requests still open has an `unfinished` finding (a warning) giving how many,
  what they do to the success rate and the percentiles, and that a longer drain, or the automatic
  one, lets them finish. The automatic drain waits until every client has finished or given up, so
  only a drain set shorter brings it.
- A group of seeds whose finished runs agree gives no verdict until every run has finished, and its
  summary says how many have ("2 of 3 runs finished"). Runs that disagree are borderline whatever
  the rest do. The web app's range does the same.
- A sweep whose heaviest completed step meets the objectives, with steps above it that have no
  result, says how many have none instead of claiming no saturation. The web app's does the same,
  held to a case the engine writes.
- The kernel refuses a delay that is not a number.

The engine moves to 1.6.8.

### Consequences

- Good, because a verdict no longer stands for runs, steps or requests it did not see.
- Bad, because a group of seeds shows no verdict while its last run is still going, and none at all
  once a run has failed or been cancelled (the API's `partial` group): its runs' figures stay, the
  web app says how many did not finish, and a new group of seeds gives the verdict.
- Neutral: every recorded seed summary has an unfinished run, so the frozen engine's verdict over
  the finished ones departs on purpose (`UnfinishedSeedDepartures`). No recorded run or sweep
  changes.

### Confirmation

`UnfinishedRequestsTests` runs clients whose drain ends before their requests, and with the
automatic drain. `SeedSummaryTests`, `SweepAnalysisTests` and `SimulationTests` cover the seeds,
the sweep and the kernel; the web app's `seed-groups.test.ts` and `sweep.test.ts` mirror them.
