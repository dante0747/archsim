---
status: proposed
date: 2026-12-04
decision-makers: Majid Abarghooei (owner)
---

# 0132. Record how long each container's threads wait for a CPU in every measured repeat

## Context and Problem Statement

P5b of the accuracy programme ([docs/accuracy-program.md](../accuracy-program.md)) found
java-mixed's and go-mixed's reads waiting tens of milliseconds at the p95, mostly outside
PostgreSQL's statements, with their services' CPUs 54% to 83% busy on average. A plain CPU queue
at those busy cores (M/M/c) waits a few milliseconds at most at the p95. Two kinds of hypothesis
remained, which P5b's figures could not tell apart:

- something that holds a request across many short waits: a connection held while its thread
  waits for a CPU, or a thread held while its request waits for a connection;
- waits longer than a plain queue's: correlated bursts, a pool releasing many waiters at once, a
  collector's pause, the scheduler's time slices.

P5c tried the first in a throwaway prototype of P8's mechanism: a connection held by its caller
from the moment it takes one until it has a CPU again, and the request's CPU in segments around
its calls. Resimulated in-sample on the kept runs of java-mixed, go-mixed, pg-mixed and chain
with the designs off the host, it left java-mixed's, go-mixed's and chain's knees within a point
of where they were. It moved pg-mixed's down by up to 14 points (its latest run's error from −24%
to −38%), the others by 4 points or less, and its median absolute error from 23.4% to 23.5%. So
it brought no stack's median knee error closer by more than a point. The likely reason, not
measured in the prototype: the waits it holds a connection across are a plain queue's, which are
short below the knee, so the pool never fills before the CPU does.

What would tell the two kinds apart is how long the threads wait for a CPU, not how often. A
container's `cpuWaitShare` is cpu.pressure's "some", which the kernel tracks on each CPU and
averages over the container's CPUs, so on c busy CPUs one waiting task counts 1/c. (Corrected on
4 Dec 2026: this ADR first called it the share of time at least one task waited.) Either way, a
run queue with a given share can hold a few long waits or many short ones. The services cannot
report their own run queues without changing their images, and ADR-0129 keeps the images as
registered until the third held-out set is measured. What can be read without changing a
service?

## Decision Drivers

- No change to a service or its image (ADR-0129).
- Nothing read inside the measured window (ADR-0127's perturbation check, ADR-0131's read order).
- A figure that compares with a plain queue's without knowing how a request's CPU is split into
  bursts.

## Considered Options

- (a) Each thread's scheduler counters, `/proc/<pid>/task/<tid>/schedstat` (its time on a CPU,
  its time waiting on a run queue, and its runs), read in each modelled container before and
  after every measured repeat
- (b) Each thread's longest wait, `/proc/<pid>/sched`'s `wait_max`
- (c) An eBPF probe of every wake-up's delay: a run-queue latency histogram per container
- (d) The runtimes' own scheduling metrics: Go's `/sched/latencies`, the JVM's safepoints, Node.js's
  event-loop delay

## Decision Outcome

Chosen option: (a).

- **What each repeat records** (`threads` in `measured.json`'s repeats, `ThreadWindow`, per
  modelled container): the threads seen at the second reading (`count`), those that started and
  ended between the readings, and their time on a CPU (`runMs`), their time waiting for one
  (`waitMs`) and their runs.
- **The figure it gives.** The wait per request: `waitMs` over the requests the service served
  between the readings (its handler's count in `server.timings`, which spans k6's warm-up as well
  as its window). Take an M/M/c queue: c servers for the cpuset's CPUs, a request's CPU s, the
  load a = λ·s in busy cores, and C Erlang's C formula, the chance a task waits. There a request
  waits C·s/(c − a) on average however its CPU is split into bursts: k bursts of s/k each wait
  C·(s/k)/(c − a). So the mean wait per request holds against a plain queue's at the same busy
  cores without knowing the bursts.
- **When it is read.** Inside PostgreSQL's window (ADR-0131) and outside the measured one:
  - the first reading just after PostgreSQL's statistics are cleared and read, ahead of the
    service's reset;
  - the second after k6's run and after the containers' CPU over the repeat has been read, just
    before PostgreSQL's second reading.

  So the readings' own CPU is not the repeat's. Neither window counts the other's processes:
  PostgreSQL's probe forks a backend for its `psql` outside the threads' window, and the threads'
  reading is no PostgreSQL process. PostgreSQL's window now opens a few seconds before the
  service's reset, where ADR-0131 has it just before: no request reaches PostgreSQL in those
  seconds, so only its session time and its idle background CPU count them.
- **How it is read.** One `docker compose exec -T <service> sh -s` per container, with the script
  as its input, so that no quote passes through a command line (Java on Windows passes an
  argument's quotes on unescaped):
  `echo "$$"`, then `exec grep -sH . /proc/[0-9]*/task/*/schedstat`. The shell prints its pid,
  then becomes the `grep`, so the reading's own lines carry a pid it can leave out.
  - **The exit status is not read.** `grep` exits 2 when a thread ends between the shell's listing
    and its reading, and the other threads' lines are whole.
  - **A failed reading.** A container whose threads cannot be read is left out, and the log says
    why.
  - **The images.** It needs `sh` and `grep`. All seven images it reads have them: PostgreSQL's,
    the four services', Redis's and Kafka's, checked on Docker Desktop's kernel (6.18, WSL2).
- **What it cannot see.** A runtime's own queue: Node.js's event loop and Go's goroutines wait in
  user space, out of the kernel's sight. The figure is for Java's and Python's threads and for
  PostgreSQL's processes; Node.js's and Go's are recorded and read as their runtime threads'
  only.
- **Threads that come and go.** A thread that starts between the readings counts from its start.
  One that ends between them takes what it did with it, and only the count of those is kept.

### Consequences

- Good: how long the threads wait, beside how often, with no service changed and nothing read in
  the window.
- Good: a figure a plain queue's mean can be held against, whatever the bursts.
- Bad: a mean, not a distribution. A few long waits and many short ones give the same wait per
  request; only a figure against the same busy cores tells them from a plain queue.
- Bad: blind to the runtimes' own queues (Node.js, Go).
- Neutral: one more `docker compose exec` per container at each end of a repeat, outside the
  window, and a few seconds more per repeat.

### Confirmation

- `ThreadSnapshotTests`: a listing parsed, the reader's own process left out, a line cut short
  skipped.
- `ThreadWindowTests`: the counters between two snapshots; threads that start, end or reuse an id,
  by any counter falling; a service read once left out.
- `ThreadProbeTests`: the script given as the shell's input, a failed reading left out with the
  log saying why, a listing that exited with 2 kept.
- `RepeatProbesTests`: the threads read inside PostgreSQL's window, and nothing recorded when
  nothing was read twice.
- `MeasurementTests`: the repeat's `threads`, and the readings' CPU kept out of the containers'
  shares. That test fails with the second reading taken before the containers' CPU.
- A `tail-check` on Docker, P5d's, showing the figure on each stack.

## Pros and Cons of the Options

### (b) each thread's longest wait

Good, because a long wait would show directly. Bad, because Docker Desktop's kernel (6.18, WSL2)
is built without the scheduler's statistics: the `kernel.sched_schedstats` setting it would have
is absent.

### (c) an eBPF probe

Good, because it gives the distribution of the waits. Bad, because it needs a privileged
container with a tracing toolchain the harness has no image for, and whether the WSL2 kernel
supports it is unchecked.

### (d) the runtimes' own metrics

Good, because they see the runtimes' own queues. Bad, because each needs a change to a service
(ADR-0129).
