---
status: proposed
date: 2026-12-04
decision-makers: Majid Abarghooei (owner)
---

# 0130. Count each part's CPU from its own counters, and drop the probe's host penalty with the tail model

## Context and Problem Statement

[ADR-0095](0095-run-the-benchmark-designs-on-the-laptops-fitted-host-machine-and-let-a-freeze-name-it.md)
puts the benchmark designs on the laptop's fitted host machine. Every part's CPU work slows as
the machine's busy threads rise, at a sibling speed of 0.47 and an all-core clock of 0.805, both
fitted on a fixed unit of V8 work (the contention check's probe). The inputs are scaled up by the
same speed at the top calibration pass, so the model matches the pass there and slows the parts
above it.

The accuracy review of 2 Dec 2026 found that the parts' own counters show no such slowdown. It
also found that the Java and Go stacks' knees are right only because the inflated CPU saturates
the model where the real tail blows up. The programme's P4 asked to replace the probe-derived
penalty with contention fitted per part from its own CPU per request under load
([docs/accuracy-program.md](../accuracy-program.md)). What does each part's own CPU say, and what
replaces the penalty?

## Decision Drivers

- A knee in the right place with the wrong mechanism is not an improvement (the programme's
  ground rules).
- A model change merges only when ADR-0126's rules find no regression
  ([ADR-0126](0126-judge-a-model-by-how-it-reaches-its-knee.md)).
- Each part's CPU per request is measured on every calibration pass and every measured step: its
  container's busy cores over the throughput.

## The evidence

From the kept runs as they are, checked at #67's head `8235cd01` (`main` has its tree at
`028cafcb`; the engine and the harness are those of `aa60a0b6`):

- **Each part's own CPU per request does not rise with the machine's load, but on the Python
  services.** These are the latest runs, from the step nearest a quarter of the knee to the
  highest measured step below both knees. Across them the machine's busy threads rise from about 1
  to 4 on the busiest stacks (to 0.9–1.0 on the hot rows, 1.6 on go-pool):
  - It falls on most parts:
    - the cache stacks: service to 0.63–0.67 of its quarter-knee value, PostgreSQL to 0.54–0.80,
      Redis to 0.55–0.63;
    - Kafka's consumer to 0.24;
    - pg-mixed's service to 0.75;
    - go-mixed's service to 0.82;
    - go-pool's, chain's and the hot rows' other parts to 0.73–0.93.
  - It is flat on java-mixed's service and PostgreSQL (1.02, 1.03) and on go-mixed's PostgreSQL
    (1.06).
  - It rises on the Python services: python-cores 1.07, python-wide 1.09, python-mixed 1.16. It
    also rises on pg-hot-row's PostgreSQL (1.17), with the machine at 0.9 busy cores, where the
    hot row's lock sets the cost.
- **The model's busy cores at the highest ladder step below both knees are 10% to 94% high on
  most stacks.** With the host, predicted over measured:
  - java-mixed's service 1.43 and its PostgreSQL 1.62;
  - go-mixed's 1.49 and 1.33;
  - python-wide's 1.67 and 1.94;
  - pg-mixed's 1.58 and 1.43;
  - the cache stacks' Redis 1.57–1.65.

  The Python services on two CPUs are at 1.00–1.05 and the hot rows at 0.72–0.98.
- **Without the host, the parts' CPU comes out right, and the knees come out late.** Every kept
  run re-simulated in-sample: without the host (`BENCH_HOST=off`, label `1.6.4-law`) against with
  it (`1.6.4-host`). By ADR-0126's rules (`judge`, 97 runs paired, 10 disturbed left out):
  - **Busy cores:** 34 runs newly pass and 1 newly fails (McNemar p = 1.05e-9 better). Over the
    counted runs that is 84 of 97 passing, where it was 51.
  - **Knee:** 38 runs better, 44 worse and 15 ties (sign test p = 0.29 worse, 0.78 better).
    - Without the host, nine runs' predicted knee lies above every measured step: java-mixed's,
      go-mixed's and python-wide's protocol-v7 runs, +25% to +81% at the knee the simulation
      searched.
    - They count in the sign test, as worse. The median absolute error, which the judge takes
      over the 88 runs both labels place on the ladder, falls from 15.1% to 12.9%.
    - With those nine counted at their searched knees, the development page's 97 counted runs
      give a median of about 15% with the host and 16% without.
    - So on all the runs the knee gets no better, and the page's "13% over 88 counted runs"
      leaves the nine out.
  - **Shape:** 5 runs newly pass and 1 newly fails (p = 0.11 better).
  - **Bottleneck:** 3 runs newly pass and 10 newly fail (p = 0.046 worse).
  - **Verdict:** "regresses (bottleneck): it does not merge as it is".
- **The latest runs' knees without the host.** Predicted over measured:
  - java-mixed +57% (8,150 against 5,178 req/s);
  - go-mixed +81%;
  - chain +45%;
  - python-wide +30%;
  - python-mixed +22%;
  - go-pool +16%;
  - cache-aside +15%;
  - Kafka +14%;
  - python-cores +9%;
  - cache-miss +7%;
  - cache-ttl and pg-hot-row +5%;
  - java-hot-row -2%;
  - pg-mixed -22%.

  The model saturates only when a part's CPUs fill. The measured knees come with the busiest
  container at 56% (go-mixed) to 94% (python-cores, cache-miss) of its CPUs, where P3 found the
  tasks waiting for a CPU, a thread or a connection ahead of the handler. On the hot rows and
  go-pool it is at 17% to 25%, where a lock or a pool sets the knee.
- **No part needs a contention term to pass the busy-cores check, but residuals remain.** A part's
  own contention is already in its measured cost: the cost law (ADR-0093) for the service, the top
  pass for the others. Without the host, at the steps up to each latest run's measured knee:
  - the Python services' model CPU is at 0.95–0.98 of measured, and java-mixed's service at 0.91;
  - PostgreSQL falls behind as the machine fills on the two busiest stacks: go-mixed's from 0.94
    of measured at half the knee to 0.83–0.85 just below it, java-mixed's at 0.89–0.94;
  - Redis runs ahead of measured past the top calibration pass, from about 1 to 1.34–1.51 just
    below the cache stacks' knees, since its own cost keeps falling;
  - pg-mixed's service stays 1.20–1.44 high, since its staircase ended at 743 req/s.

  Each top calibration pass sits below the knee: at 0.69–0.70 of it on java-mixed and go-mixed,
  0.51–0.58 on the cache stacks. What a part costs between that pass and the knee is
  extrapolated. A cost law per part (PostgreSQL's, Redis's), or a contention term for
  PostgreSQL, is left for after P5: the busy-cores check passes without it.

## Considered Options

- (a) Count each part's CPU from its own counters, without the probe's penalty, and switch the
  designs over together with P5's model of the tail
- (b) Switch now
- (c) Fit a sibling speed per part on the calibration staircase, with its cost law
- (d) Keep the probe's penalty

## Decision Outcome

Chosen option: (a).
- **The CPU basis.** The model's CPU per request for each part is what its own counters measured:
  the cost law for the service, the top pass for the others. There is no machine-wide slowdown on
  top. This is the designs' `BENCH_HOST=off`.
- **The switch waits for P5.** Removing the penalty alone regresses by ADR-0126's rules: it
  removes the one thing that brought the knees down. So the default stays `on` until P5 models
  what makes the knee come before the CPUs fill. P5's change is then judged against `1.6.4-host`
  with the designs off the host. The two change the model together or not at all.
- **P5's targets, from this evidence:**
  - the bottleneck check, which the switch alone makes worse;
  - the knee, which without the host comes late everywhere the tail sets it;
  - the busy cores must stay where `1.6.4-law` has them (84 of 97 runs).
- **The probe's machinery stays.** It stays for the engines frozen on it (1.6.0's freeze names its
  `hostFit`) and for re-simulating with it. An engine frozen for the third held-out set names no
  fit once the default is off.

### Consequences

- Good, because the model's busy cores, which the cost and auto-sizing read, can be right at
  every step: 84 of 97 runs pass without the penalty, against 51 with it.
- Good, because P5 starts from a model whose CPU is measured, not inflated, so what it adds for
  the tail can be judged on its own.
- Bad, because until P5 lands the model on `main` keeps the inflated CPU, and the busy cores the
  page reports stay as they are.
- Bad, because the two development labels (7 MB) are kept as the evidence, as earlier labels are.

### Confirmation

- `resimulate --label 1.6.4-host` and `BENCH_HOST=off resimulate --label 1.6.4-law` at
  `8235cd01`, with nothing uncommitted. The development checks are committed under
  `benchmarks/results/dev/`, and their counts are on `docs/validation/dev-checks.md`.
- `judge --before 1.6.4-host --after 1.6.4-law --calibration`, whose output is quoted above.
- P5's pull request judges the switch.

## Pros and Cons of the Options

### (b) Switch now

- Good, because the busy cores improve at once.
- Bad, because ADR-0126's rules find it regressing (the bottleneck), and the knee gets no better.

### (c) A sibling speed per part

- Good, because it is what "contention fitted per part" asks for literally, and the engine reads a
  part's own `siblingSpeed` already ([ADR-0091](0091-count-a-vcpu-as-a-hyperthread-unless-the-design-or-its-instance-family-says-otherwise.md)).
- Good, because anchored at the top calibration pass it would move every step from there to the
  knee, where PostgreSQL falls behind on the busiest stacks.
- Bad, because no part needs it to pass the busy-cores check, and the knee is set by the tail, not
  by the CPU. With the cost law it makes four numbers on a staircase of three to five rates.

### (d) Keep the penalty

- Good, because the knees stay where they are.
- Bad, because they stay there for the wrong reason, with every part's CPU too high near the knee.

## More Information

- The review and the programme: [docs/accuracy-program.md](../accuracy-program.md), P4.
- The tail P5 models: P3's evidence in the same file.
- The figures above come from scripts run on the kept runs; the tracker's P4 section lists them.
