# Implementation status

What is known to be limited or not yet checked. What has shipped is in the
[changelog](CHANGELOG.md), and why in the [decision records](docs/adr/README.md). What comes next is
in the [roadmap](docs/roadmap.md) and, for accuracy, the
[accuracy programme](docs/accuracy-program.md). Bugs are
[issues labelled `bug`](https://github.com/dante0747/archsim/issues?q=is%3Aissue+label%3Abug).

## Known limitations

### The model

- No technology is validated yet; the [accuracy report](docs/validation.md) gives the latest
  errors and what a tier would need (a second machine, for one). Every illustrative number is in
  [assumptions](docs/assumptions.md), and what is not modelled at all in the
  [simulation model](docs/simulation-model.md#what-is-not-modeled).
- A service's CPU per request follows its calibrated load curve (`serviceTimeByLoad`) only inside
  the measured range. Above it the last point's cost holds, though real stacks often keep getting
  cheaper, so calibrate up to the load you size for. Without a load curve a part has one CPU cost
  per request. The Kafka broker and its consumers have no CPU or memory in the model.
- A vCPU counts as a hyperthread at a sibling speed of 0.6 by default
  ([ADR-0091](docs/adr/0091-count-a-vcpu-as-a-hyperthread-unless-the-design-or-its-instance-family-says-otherwise.md)).
  Real workloads spread from 0.45 to 0.86, and the benchmarks cannot check it. Pods on Kubernetes
  count whole cores. A design imported from a Terraform plan has no `pricing`, so its parts count
  hyperthreads even on a Graviton type.
- The instant estimate spreads a sharded part's load evenly over its shards, so a hot key's shard
  fills before it says, and it has no row-lock wait. Sizing and the design review count a
  read-through cache's requests but not the commands that fill its misses
  ([ADR-0092](docs/adr/0092-spread-a-caches-commands-over-its-shards-and-count-its-fills.md)).
- Client groups share one workload: one read/write mix and pattern. Call graphs are synchronous and
  acyclic, dependencies are called one after another, and there are no closed-loop users.
- A client's `timeoutMs` applies per attempt, not as a total deadline. Link retries also fire on
  instant rejections (`queue_full`).
- Wasted work is counted only for requests whose client gave up, not for work that continues after
  an internal dependency times out.
- GC pauses, JIT warm-up, cold starts, replica replay cost and log flush times are illustrative
  typical values, labelled in the UI. Row locks follow the workload's Zipf keyspace, so write
  contention depends on the skew you assume.
- `throughputRps` counts by completion time and can be slightly above `offeredRps`. "Queue kept
  growing" needs at least four time buckets inside the measurement window.
- The breaking-point sweep uses short steps: an autoscaled service starts each step at its
  configured replicas, so the sweep measures capacity before the scaler reacts.

### Inputs and outputs

- Prices are AWS us-east-1 on-demand list prices, without discounts, data transfer or multi-AZ
  pricing; other providers have refresh commands but no shipped snapshot
  ([pricing](docs/pricing.md)). A typed price equal to a preset's value counts as illustrative.
- Calibration fits one time range at a time, needs a hand-written mapping, and reads OTLP as JSON
  only ([calibration](docs/calibration.md#limits)).
- Imports read what the files state: no latency, traffic or call graph beyond links and URLs.
  Terraform target groups and listeners are not read, so load balancer targets are guesses
  ([import](docs/import.md#limits)).
- Exports are scaffolding to review, not production configuration.

### Running it

- Sampled mode checks the request limit against the full run, so the CLI and the MCP server
  refuse a design above two million requests even when a sample would answer it.
- A worker's runs share its heap, so a run that exhausts it stops every run on that worker: the
  reaper requeues them once, then fails them. A run that ignores a cancel holds its slot until its
  thread ends.
- A requeued run starts again from the beginning. Cancelling a run held by another instance takes
  up to one heartbeat (2 s). Idle workers check the queue once a second, and hosts sharing a
  database need synchronised clocks for leases.
- Without `ARCHSIM_AUTH_MODE=oauth` the app is single-user, so keep it on localhost. Real OAuth
  apps have not been tried yet.

### The web app

- Checked by hand in Chromium only. Not checked: other browsers, touch devices, screen readers
  beyond basic labels, replay smoothness above about 50 parts. No automated accessibility audit
  and no visual-regression tests. The end-to-end tests (`apps/web/e2e`) run in Chromium only.
- The editor is designed for desktop screens; tablet widths work. At 1100 px wide with both side
  panels open, the design review pill overlaps the zoom toolbar.
- Replay resolution is one report bucket (1 s), and the browser throttles playback in a background
  tab. The dashboard redraws about every 60 ms.
- After a reload, a chaos pad whose failure is planned is no longer lit, although the failure is
  still planned and simulated.
- The README screenshots and demo GIF date from 2026-11-14 (engine 1.0.0). Retake them with
  `npm run e2e:capture` after visible changes.

## Waiting on others

- TypeScript 7 and ESLint 10 wait until typescript-eslint and eslint-config-next support them;
  `.github/dependabot.yml` ignores both until then.
