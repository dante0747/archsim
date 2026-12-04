---
status: proposed
date: 2026-12-04
decision-makers: Majid Abarghooei (owner)
---

# 0131. Record PostgreSQL's own time in every measured repeat

## Context and Problem Statement

P3 of the accuracy programme measured what sets the tail of five stacks
([docs/accuracy-program.md](../accuracy-program.md)), with the instruments of
[ADR-0127](0127-record-where-a-requests-time-goes-in-every-measured-repeat.md). Two of its
findings point into PostgreSQL's calls, and the repeats could not see into them:

- **pg-mixed's tail is in its database calls.** At the knee 94% of the p95 is in them, while the
  handler's own work takes 0.01 ms. One repeat in three at half the knee has a stall in those
  calls with nothing full.
- **java-mixed's calls hold 17 to 50 ms at the p95.** That suggests requests wait for a thread or
  a connection the calls keep. The pools' waits are not recorded, so that is an inference.

The service times each call from its side: the wait for a connection, the network, PostgreSQL's
own work and the client's run queue together. A stall inside PostgreSQL cannot yet be told from a
wait for a connection or for the event loop. P5 models the tail, and its first step, as P3
concluded, is to record PostgreSQL's own time per repeat.

The services cannot report their pools' waits without changing their images, and ADR-0129 keeps
the images as registered until the third held-out set is measured. So what can be read from
PostgreSQL itself, without changing a service?

## Decision Drivers

- No change to a service or its image (ADR-0129).
- Nothing read inside the measured window, so that the instrument costs the stack nothing
  there: ADR-0127's perturbation check found k6's breakdown costing its CPU.
- The same requests as the service's own figures: k6's warm-up and its window.

## Considered Options

- (a) The calibration's PostgreSQL probe around every measured repeat: `pg_stat_statements`
  cleared just before the service's reset, and it, the WAL, the database's counters and each kind of
  process's CPU read again after k6's run
- (b) Sampling `pg_stat_activity` through the window for the backends' wait events
- (c) Pool waits reported by the services
- (d) PostgreSQL's log of every statement's duration

## Decision Outcome

Chosen option: (a).

- **What each repeat records** (`postgres` in `measured.json`'s repeats, `PostgresWindow`, as a
  calibration pass's `postgres` does):
  - each kind of statement the benchmark sends (read, write, insert): its calls, rows, and
    executor time's mean, spread, least and most;
  - the WAL: records, bytes, writes and syncs, and their time;
  - the database: commits, rollbacks, and time active and in sessions;
  - each kind of PostgreSQL process's CPU (backends, the WAL writer, the checkpointer, ...).
- **When it is read.**
  - `pg_stat_statements_reset()` and the first snapshot come just before the service's reset.
    The service's own figures, counted from that reset, still start as close to k6 as before, and
    no request reaches PostgreSQL in between.
  - The second snapshot comes after k6's run, and after each container's CPU over the repeat has
    been read, so the probe's own CPU in PostgreSQL's container is not the repeat's.
  - Both are outside the measured window.
- **What it costs.** Inside the window, nothing: `pg_stat_statements` is loaded on every stack
  (`compose.yaml`'s `shared_preload_libraries`) and has timed every statement of every run
  already. Each repeat takes five `docker compose exec` calls longer: three before the service's
  reset (the statistics' reset, the statistics, the processes) and two after the load.
- **Every campaign and `tail-check` records it,** since both measure through `Measurement`. The
  kept runs have none, and the reports read none: it is evidence for P5, not a model input.

### Consequences

- Good, because a database call's time can be split into PostgreSQL's executor time and the rest
  (connection, network, run queues), the split P5 needs before it models the calls.
- Good, because a stall in PostgreSQL shows in its executor time's most, and a checkpoint or WAL
  flush in the WAL's counters, per repeat.
- Bad, because `pg_stat_statements` gives the executor time's mean, spread and extremes, not its
  percentiles. The split is in means, beside the service's percentiles.
- Bad, because the executor time leaves out the time a backend waits to be scheduled before it
  reads the query. That is in the rest, with the network.

### Confirmation

- `MeasurementTests`:
  - a repeat records PostgreSQL's window, with the statements as read after the repeat and the
    WAL as the difference over it, in the repeat's fields in order;
  - the probe's own CPU in PostgreSQL's container stays out of the containers' shares.
- P5's tail checks record it on the stacks P3 checked.

## Pros and Cons of the Options

### (b) Sampling `pg_stat_activity`

- Good, because it shows what each backend waits on (locks, I/O, the client).
- Bad, because it reads PostgreSQL inside the window, a query every so often, which costs the
  stack something and samples coarsely.

### (c) Pool waits from the services

- Good, because they are the waits P3 inferred.
- Bad, because they change every service's image, which ADR-0129 keeps as registered until the
  third held-out set is measured.

### (d) Every statement's duration in the log

- Good, because it gives percentiles.
- Bad, because writing a log line for every statement costs PostgreSQL I/O and CPU at thousands
  of statements a second.

## More Information

- The probe and the window: `probes/PostgresProbe`, `probes/PostgresWindow`, and
  `postgres-stats.sql`.
- P3's findings and what P5 takes from them: [docs/accuracy-program.md](../accuracy-program.md).
