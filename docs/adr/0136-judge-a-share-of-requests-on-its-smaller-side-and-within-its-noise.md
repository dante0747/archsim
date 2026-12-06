---
status: proposed
date: 2026-12-06
decision-makers: Majid Abarghooei (owner)
---

# 0136. Judge a share of requests on its smaller side, and within its noise

## Context and Problem Statement

A comparison calls a figure about the same when it moved less than 3% of the first run's
(`KpiChange`). Its verdicts are a contract: `GET /compare`, the MCP `compare` tool and the web
app's Compare tab show them. On a success rate near 1 the band hides almost any change: 99.9% to
97.0% succeeding, thirty times the requests that did not, was about the same, while the error
row of the same comparison said worse. Three recorded template comparisons had the same flaw,
the LLM template's cache-down scenario among them (100% to 99.36%). A band applied blindly the
other way is no better: a change of a request or two among a few hundred reads as worse.

How should a comparison judge a change in a share of requests?

## Considered Options

- Where the band applies: the share itself; its complement; the side that was the smaller in
  the first run; an absolute band in percentage points
- How noise is told apart: none; a pooled two-proportion z test; Fisher's exact test; Wilson
  intervals
- Which rows: the success rate alone, or every share of requests

## Decision Outcome

- The success, error and timeout rates are shares of the requests a run counted. Each is judged
  on its side that was the smaller in the first run, with the same 3% band: 99.9% to 97.0%
  succeeding is judged on 0.1% to 3.0% not succeeding, 20% to 22% on itself. The complement
  alone would blunt a share below one half; an absolute band would treat 0.1% to 0.2% like
  50.0% to 50.1%.
- A share is also about the same when it moved less than two standard errors of the difference
  between the two runs' shares, pooled over the requests each counted (`arrived`). It needs
  both counts. A z test is one line beside the band; Fisher's test is exact but heavier to
  compute and explain.
- Every share is judged so, so a comparison's success and error rows agree.
- No run's figures change, so the engine's version does not move. The frozen engine's recorded
  comparisons that depart are read as recorded (`RequestShareDepartures`).

### Consequences

- Good, because a comparison no longer calls a real change in what succeeds about the same, nor
  a request or two of noise a change.
- Bad, because the test is approximate in two ways, both towards calling a change. With few
  requests that did not succeed, the pooled z test is anti-conservative: 0 against 5 in 600 each
  is 2.24 standard errors, worse, where Fisher's exact test gives a p of about 0.06. And it takes
  requests as independent, where a run's failures cluster in bursts and fault windows, so it
  understates the noise between runs.
- Neutral: a share is judged without the noise test where a run did not count its requests.

### Confirmation

`KpiChangeTests` pins each side, the band without counts, the noise with them, a run that did
not count, and that one comparison's success and error rows agree. `RequestShareDeparturesTests`
holds the departure to verdicts on the same figures that point the way they moved or call them
the same.
