# A throwaway prototype of P8's mechanism, resimulated in-sample (4 Dec 2026)

P5b ([docs/accuracy-program.md](../../../../docs/accuracy-program.md), P5) left two kinds of
hypothesis for java-mixed's and go-mixed's tails: something that holds a request across many
short waits, or waits longer than a plain queue's. The first kind is P8's mechanism, which the
engine lacks:
- it holds a database connection for PostgreSQL's own time only (`Operation.java`);
- it runs all of a request's CPU before its calls (`Serving.java`).

Before building it, P5c tried it as a throwaway change to the engine. It was resimulated
in-sample on the kept runs of four stacks, with the designs off the host as P5's plan judges
them. It was never meant to merge.

## What the prototype does

`prototype.patch` applies to `main` at `6e89b4f1`. It is switched on by environment variables:
- `ARCHSIM_PROTO_POOL=1`: a call to a database first takes a connection from a pool of
  `ARCHSIM_PROTO_POOL_SIZE` (10 by default, every stack's pool here) that belongs to the caller's
  link. It holds that connection across both network legs and the database's work, until the
  caller has its CPU again after the answer.
- `ARCHSIM_PROTO_AFTER=0.5`: half of a request's CPU runs after its calls' answers.
  - A thread pool's request takes a core again for it, first come first served with the others.
  - An event loop's request takes the loop again.
  - A request that makes no call keeps all its CPU before.

  The half was fixed before any run, as the even split: parsing, routing and sending before;
  decoding, serializing and writing after. Nothing was tuned on the results.

The database's own connection limit and everything else stay as they are.

## How it ran

In a separate worktree of `6e89b4f1` with the patch applied:

    BENCH_HOST=off ARCHSIM_PROTO_POOL=1 ARCHSIM_PROTO_AFTER=0.5 \
      ./gradlew :archsim-benchmarks:run --args="resimulate --only <experiment> --label 1.6.4-proto-a"

for java-mixed, go-mixed, pg-mixed and chain. `compare.py` then sets each kept run's predicted
knee against the measured one under the committed labels `1.6.4-host` and `1.6.4-law` and the
prototype's:

    python compare.py <worktree>/benchmarks/results/dev 1.6.4-host,1.6.4-law,1.6.4-proto-a \
      java-mixed,go-mixed,pg-mixed,chain

Its output is `knees.txt`. The prototype's development checks were not committed: they come from
an engine the repository does not have.

## What it found

Each kept run's knee error (predicted over measured, less one), with the host (`1.6.4-host`),
without it (`1.6.4-law`), and without it under the prototype:

| Experiment | Runs | With the host | Without | Without, the prototype |
| --- | --- | --- | --- | --- |
| java-mixed | 6 (3 on the ladder without the host) | −18% to −1% | +64% to +89% | +64% to +89% |
| go-mixed | 6 (3 on the ladder without the host) | −21% to +2% | +58% to +73% | +58% to +73% |
| chain | 6 | −7% to +11% | +25% to +43% | +25% to +43% |
| pg-mixed | 18 | −78% to +289% | −78% to +387% | −80% to +386% |

- On java-mixed, go-mixed and chain no knee moved by more than a point.
- pg-mixed's moved by up to 14 points: its latest run went from −24% to −38%, and the others moved
  by 4 points or less. Its median absolute error went from 23.4% to 23.5%.

**Why it barely moves** (an explanation, not measured in the prototype). In the model a
connection is held across waits that are a plain queue's: the caller's run queue at its busy
cores, PostgreSQL's queue, the network legs. Those waits are short below the knee, so a pool of
10 never fills before the CPU does, and the knee stays where the CPU fills.

The first kind of hypothesis, modelled with a plain queue's waits, therefore brought no stack's
median knee error closer by more than a point. P8 keeps its mechanism, and P5c turns first to
what tells the two kinds apart: how long each container's threads wait for a CPU
([ADR-0132](../../../../docs/adr/0132-record-how-long-each-containers-threads-wait-for-a-cpu-in-every-measured-repeat.md)).
