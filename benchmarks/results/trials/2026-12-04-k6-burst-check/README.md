# k6 at pg-bursty's peaks (4 Dec 2026)

[ADR-0128](../../../../docs/adr/0128-load-a-step-in-bursts-at-its-mean-rate-and-simulate-the-same-bursts.md)
asks for a bursty experiment's peak, not its mean, to be checked against what k6 can send before
the experiment is registered.
[ADR-0129](../../../../docs/adr/0129-register-a-third-held-out-set-before-the-model-changes-p4-to-p8.md)
registers pg-bursty: pg-mixed's traffic in a 5 s square wave at 1.5 and 0.5 times the mean, with
k6 on CPUs 0,1,6,7. At a step that meets the objective its peaks reach 1.5 times its knee. That
knee is expected no higher than pg-mixed's, 4,934 req/s at the most, so the peaks reach about
7,400 req/s. What this check shows decides whether pg-bursty runs as registered.

The committed runs could not settle it. k6 has run at these rates before, but only at steps past
a stack's knee. There the service's latency holds the virtual users, and a dropped request cannot
be told apart from the stack's own queue.

## How

`k6_burst_check.py` sends pg-bursty's wave (load.js's `BURST=5:1.5`, with the virtual users the
harness gives its peak):
- **Rates:** means of 4,000, 5,000 and 6,000 req/s, so peaks of 6,000, 7,500 and 9,000, twice
  each, with protocol v7's 5 s warm-up and 20 s window.
- **Target:** go-mixed's stack, started afresh by `smoke go-mixed --keep`, where k6 has CPUs
  0,1,6,7 as on pg-mixed's stack. k6 calls the health endpoint, which does no work, so the
  service's latency holds no virtual user and anything dropped is k6's own.
- **What it reads,** as the harness reads a measured window:
  - k6's busy cores from its container's cgroup, 2 s into the window to 2 s before its end
    (`K6Cpu`);
  - the share of that time k6's tasks waited for a CPU (its cgroup's `cpu.pressure`, as
    `k6CpuWaitShare`);
  - from k6's summary, the requests sent, dropped and failed and the latency (`K6Measured`);
  - k6's busy cores every half second, which show the wave it sent.

go-mixed is spent (the first held-out set's), and pg-bursty's own traffic was not sent, since it
is sealed. Nothing calibrated or measured a held-out experiment. The laptop was on mains power,
with no build or other benchmark running.

## What it showed

`k6-burst-check.json` holds every run:

| Mean (req/s) | Peak (req/s) | Virtual users | k6's busy cores | k6 waiting for a CPU | Sent, of the mean's | Dropped | p95 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 4,000 | 6,000 | 1,550 | 1.58, 1.61 | 5.1%, 5.0% | 99.93%, 99.90% | 0, 0 | 5.4 ms, 4.4 ms |
| 5,000 | 7,500 | 1,925 | 1.52, 1.75 | 4.1%, 6.4% | 99.91%, 99.93% | 0, 0 | 1.7 ms, 1.1 ms |
| 6,000 | 9,000 | 2,300 | 1.86, 1.58 | 5.7%, 5.2% | 99.89%, 99.90% | 0, 0 | 2.7 ms, 0.5 ms |

- **k6 sent every peak checked, 9,000 req/s included.** It dropped and failed no request.
- **It kept to the mean.** It sent 99.89% to 99.93% of the requests the mean asks for. The wave's
  stages leave about a tenth of a percent unsent, far inside the 3% a knee is measured to.
- **It sent the wave.** Its busy cores every half second alternate with the wave's 5 s period.
  Over each run's bursts they averaged 1.9 to 2.5 cores, and over its lulls 0.8 to 1.2. That is a
  difference of 0.9 to 1.4 cores, against at most 0.5 when the same readings are split at a 3 s
  or 7 s period.
- **CPU to spare up to 7,500 req/s, not at 9,000.**
  - Up to the 7,500 req/s peak, each burst averaged at most 2.5 of k6's 4 CPUs. That is under the
    80% (3.2 CPUs) that P3's rules ask of a load generator before clearing it from a tail. Single
    half-second readings reached 3.0 and 3.4.
  - At 9,000 req/s one burst averaged 3.2 CPUs, that line, and one reading reached 3.8, though
    nothing was dropped.
- **The testbed made k6 wait, not the peaks.** k6's tasks waited for a CPU for 4% to 6% of each
  window. That is at or near the 5% at which P3's rules count the load generator in a tail (H4).
  It was the same at the lowest mean as at the highest, so it comes from the testbed, as P3 found
  at the stacks' knees (6% to 8%), and not from the bursts' peaks. Every experiment measured on
  this laptop has it, and a testbed with the load generator on its own machine is P9's case.

pg-bursty's peaks are expected near 7,400 req/s, where k6 sent every request with CPU to spare.
So pg-bursty runs as registered, with k6 on CPUs 0,1,6,7.
