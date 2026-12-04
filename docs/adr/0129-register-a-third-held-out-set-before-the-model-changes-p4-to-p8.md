---
status: proposed
date: 2026-12-04
decision-makers: Majid Abarghooei (owner)
---

# 0129. Register a third held-out set before the model changes P4 to P8

## Context and Problem Statement

A held-out experiment shows the model's accuracy on a stack it was never tuned on
([ADR-0004](0004-prove-accuracy-on-sealed-held-out-experiments.md)). Both sets registered so far
are spent for the next model changes. The first (30 Oct 2026) and the second (19 Nov 2026,
[ADR-0090](0090-register-a-second-held-out-set-before-the-next-model-change.md)) were predicted,
measured and published, and the accuracy programme read them: P2 judged how each model reaches its
knee, and P3 measured what sets the tails of java-mixed, go-mixed, chain and python-wide
([docs/accuracy-program.md](../accuracy-program.md)).

The programme's next steps change the model: P4 (host contention per part), P5 (the tail
mechanisms P3 found), P6 (critical-path CPU apart from background CPU), P7 (wake-up overhead) and
P8 (client pools per caller replica). They are made with both sets in view, so their
out-of-sample accuracy can be shown only on experiments registered before them. Which experiments
are registered now?

## Decision Drivers

- Each experiment tests one claim, and what result would count against the model is written down
  before it is measured (ADR-0090).
- It is no near-copy of a spent experiment unless the one difference is what it tests.
- It runs on the services that exist; a harness capability it needs comes first, as a harness
  change, not a model change (bursts: [ADR-0128](0128-load-a-step-in-bursts-at-its-mean-rate-and-simulate-the-same-bursts.md)).
- Between them the set touches what P4 to P8 change: Java's heap and collector, Node.js's CPU per
  request that falls with load, a pool's size, bursty traffic, and the CPUs a service has.
- Its knees, and a bursty experiment's peaks, lie where k6 sends without dropping a request: what
  k6 does at a rate past a knee is not evidence, since the service's latency then holds its
  virtual users.

## Considered Options

- (a) Five experiments, each one difference from an existing one
- (b) Measure spent experiments again and count them as held out
- (c) A public benchmark (TeaStore, DeathStarBench): P10's, with stacks of its own
- (d) Wait for P9's testbed, with known hyperthread pairs and the load generator on its own machine

## Decision Outcome

Chosen option: (a), registered on 4 Dec 2026 in commit `1410bcab` and sealed like the first two
sets: only `smoke` runs them until a frozen engine has predicted them.

| Experiment | Stack | What differs | What it tests |
| --- | --- | --- | --- |
| java-small-heap | new | java-mixed's service and workload on a 256 MiB heap instead of 1 GiB (G1 kept) | Whether the pauses a calibration measures carry to the knee. A quarter of the heap makes G1 collect more often; the model takes the calibration's collections and pauses (`gcPauseMs`, `gcEveryRequests`). If its collector model holds, the knee's error is no worse than java-mixed's in the same campaign. |
| java-narrow | new | java-mixed's service and workload on one CPU instead of two | Capacity and background CPU on one CPU: the collector's and the compiler's threads take the CPU every request needs, where on two they mostly found the other free (P6). If the model counts background CPU right, the knee lies near half java-mixed's less the background's share; one well below half is background CPU the model does not see. |
| go-pool-6 | new | go-pool's service and workload with a pool of 6 connections instead of 2 | A pool's knee at another size. go-pool's two connections set its knee with the CPUs far from full, and P8 is validated on go-pool alone. With six the pool binds later; if P8's pool model is right, the knee moves as the model predicts, toward the CPUs' or the flush's limit. |
| pg-read | postgres | pg-mixed's service with reads only | Node.js's CPU per request that falls with load (the cost law, ADR-0093) on a mix it was never fitted on, with no write to flush: a knee the event loop sets alone. If the law carries to a new mix, the knee's error is no worse than pg-mixed's in the same campaign, and the service's busy cores below the knee pass P2's check. |
| pg-bursty | postgres | pg-mixed's traffic at the same mean in a 5 s square wave at 1.5 and 0.5 times it | Bursts (ADR-0128): the queue a burst builds and the lull drains, which the model simulates from the same trace. If it is right, the knee falls below pg-mixed's in the same campaign by what the simulated wave says. |

- **Read with the campaign's own runs.** P3 found the laptop's knees move between days, so each is
  read against its neighbour measured in the same campaign: java-small-heap and java-narrow
  against java-mixed, go-pool-6 against go-pool, pg-read and pg-bursty against pg-mixed.
- **Judged on how each knee is reached, not only where.** Each run is also read with P2's
  mechanism checks: each container's busy cores at every step below the knees, the latency's
  shape, and the part that binds. A knee within its error reached with the wrong part binding, or
  with the CPUs far from what was measured, counts against the model whatever its error.
- **P4 and P7 change every service's model.** Host contention per part (P4) and wake-up overhead
  in place of the rate-indexed cost curve (P7) apply to all five, so all five test them; pg-read
  tests the cost curve most directly.
- **Model changes come after the registering commit.** The engine that predicts the five is frozen
  once P4 to P8 are in ([ADR-0088](0088-freeze-the-java-engine-by-its-sources-and-fix-the-criteria-before-a-campaign.md)).
  From then on the first two sets are tuned-on for it and these five held out.
- **What the harness knows of them:**
  - java-small-heap has a runtime of its own (`java-small-heap`: Java's, its image text naming
    the 256 MiB heap) and a compose service that overrides the image's entrypoint;
  - java-narrow names one service CPU (`serviceCpus`);
  - go-pool-6 names its pool (`pool`);
  - pg-bursty names its burst (`burst`, ADR-0128).

  Their designs are built by the code that builds the others'
  (`ThirdSetDesignsTests`). Their calibration has never run, since they are sealed.
- **pg-bursty's peaks and k6, checked as ADR-0128 asks before a bursty experiment is
  registered.**
  - **The peaks.** At a step that meets the objective they reach one and a half times its knee.
    That knee is expected no higher than pg-mixed's, 4,934 req/s in its highest run, since bursts
    at the same mean load the stack harder, so the peaks reach about 7,400 req/s.
  - **Why the committed runs could not settle it.** They reached such rates only past a knee,
    where the service's latency holds k6's virtual users and a dropped request is not k6's
    alone. At go-mixed's 7,500 req/s step, 20% past that run's knee, k6 dropped 0, 1,885 and 746
    requests in the three repeats, on 2.6 of its 4 CPUs.
  - **The check.** k6 sent pg-bursty's wave to go-mixed's health endpoint, which does no work, on
    CPUs 0,1,6,7, at means of 4,000, 5,000 and 6,000 req/s (peaks up to 9,000), twice each
    ([the check](../../benchmarks/results/trials/2026-12-04-k6-burst-check/README.md)).
  - **What it showed.**
    - k6 dropped and failed nothing, and sent 99.9% of the mean's requests.
    - Up to the 7,500 req/s peak, each burst averaged at most 2.5 of its 4 CPUs. At 9,000 one
      burst averaged 3.2, P3's 80% line.
    - Its tasks waited for a CPU 4% to 6% of each window, the same at every mean: that comes from
      the testbed, as P3 found, not from the peaks.
- **Smoke-tested on registration.** Each experiment's smoke test passed on Docker on 4 Dec 2026.
  k6 sent at least 95% of the 200 requests it should have (20 req/s for 10 s) and dropped and
  failed none. The service counted every request it was sent, timed each PostgreSQL call and
  reported its collector's counts, and go-pool-6's Go service its two threads. pg-bursty's k6
  accepted its wave's stages. Neither the pool nor the heap is in a service's `/stats`, so
  go-pool-6's six connections and java-small-heap's 256 MiB are checked in the compose file
  (`ComposePoolTests`, `ComposeHeapTests`). java-narrow's one CPU is checked in its cpuset against
  its design (`CpusetsTests`).
- **Not covered: replicas.** A service of several replicas needs a load balancer in the stacks and
  a harness that reads each replica's `/stats`, and its model inputs are not calibrated (ADR-0090).
  It is left to P10.

### Consequences

- Good, because P4 to P8 can be proved out of sample, on five results nobody has seen, each
  against a neighbour of the same campaign.
- Good, because the set probes each change where it should show: the heap for P5's pauses, one
  CPU for P6, a pool for P8, bursts for P5's queues, a new mix for the cost curve P7 replaces,
  and all five for P4's contention.
- Bad, because the laptop's drift between days (P3) widens every comparison: a held-out result
  that differs from its neighbour by less than that drift says little, and the page says so.
- Bad, because java-narrow and java-small-heap share java-mixed's image: a change to the Java
  service changes all three, so the image stays as registered until the set is measured.

### Confirmation

- Tests:
  - `ExperimentsTests`: the set, its stacks, runtimes, pools and burst.
  - `ThirdSetDesignsTests`, on made-up passes shaped as each experiment's calibration records
    them:
    - each design's CPUs, workers, pool and traffic;
    - the collections a Java or Go service's calibration counts reach its design,
      java-small-heap's runtime included;
    - pg-read's inputs have no write path;
    - each design simulates, and pg-bursty's step runs its wave.
  - `ComposePoolTests` and `ComposeHeapTests`: go-pool-6's six connections and java-small-heap's
    256 MiB heap.
  - `CpusetsTests`: each new stack's CPUs, java-narrow's one.
  - `LatestRunsTests` and `ValidationPageTests`: the page lists the set as registered with no kept
    run.
  - The checks that hold every experiment's stack, cpusets and CPU topology.
- The smoke tests and k6's check above, and a campaign that refuses the set until a frozen engine
  predicts it (`SealsTests`).

## Pros and Cons of the Options

### (b) Measure spent experiments again

- Bad, because their results shaped the changes, so they cannot show those changes out of sample.

### (c) A public benchmark

- Good, because it is realistic and recognised.
- Bad, because its stacks, workloads and calibration are new parts of the harness, P10's work, and
  they would wait for it.

### (d) Wait for P9's testbed

- Good, because a testbed without the laptop's drift would sharpen every comparison.
- Bad, because P9 needs hardware the programme has not been given, and P4 to P8 would wait for it.

## More Information

- The accuracy programme and its tracker: [docs/accuracy-program.md](../accuracy-program.md).
- The first two sets: [ADR-0004](0004-prove-accuracy-on-sealed-held-out-experiments.md),
  [ADR-0090](0090-register-a-second-held-out-set-before-the-next-model-change.md).
- Bursts: [ADR-0128](0128-load-a-step-in-bursts-at-its-mean-rate-and-simulate-the-same-bursts.md).
