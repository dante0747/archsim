"""P5b's figures beside its verdicts: each step's medians with their spread, and what
PostgreSQL's counters and a plain CPU queue bound.

Written after P5b's checks ran, for the report. It decides nothing: the verdicts are
p5b_analysis.py's, written before the checks, from the rules in docs/accuracy-program.md (P5).
Every figure is computed from the files' unrounded values and printed to 3 significant figures.

For each step, the median of the repeats with the lowest and highest beside it
(median [low-high]):
- P, D, Dmed, X, Xmax and Qp, as the rules name them, and from the step's medians D - Xmax,
  Dmed - X, D / P, the writes' D / P and X / Dmed;
- A: pg_stat_database's active_time over the statements the harness keeps from
  pg_stat_statements (PostgresWindow's reads, writes and inserts; BEGIN and a pool's checks are
  left out, and active_time counts them). It holds
  parsing, planning, executing, a write's commit and its WAL flush, and any wait while a
  statement runs, but not a backend's wait to be scheduled once a message arrives; so it
  overstates a read's active time;
- F: a bound on the share of reads that were active in PostgreSQL for half the reads' p95 or
  more: Markov's inequality on a read's mean active time, itself at most active_time over the
  reads' calls, against D / 2. Since the slowest 5% of reads took D or more, at least 1 - F / 5%
  of them spent more than half their time outside PostgreSQL's statements (none, where F is 5%
  or more);
- PostgreSQL's commits over its statements, which shows how late pg_stat_database's counters
  reach the view at either end of a window;
- the WAL's mean sync, the writes' p95, and PostgreSQL's busy cores;
- for each container: Q, the share of the window its tasks waited for a CPU (P3's H2 for a
  service, Qp for PostgreSQL), its busy cores, and a plain queue at those busy cores: an M/M/c
  queue (independent arrivals, exponential bursts, c the cpuset's CPUs, a the busy cores) whose
  share of time with more ready tasks than CPUs is C * a / c (C: Erlang's C formula), with Q
  over that share, and that queue's mean and 95th-percentile wait for a request whose CPU there
  is one burst (the busy cores over k6's throughput). A single-threaded service (Node.js) queues
  in its event loop, out of the kernel's sight: its Q is not the plain queue's, though its one
  CPU is that queue;
- each container's CPU per request (the median of the repeats) against the experiment's committed
  run (benchmarks/results/<experiment>/measured.json) at the same offered load, the committed
  steps' medians interpolated linearly in the load;
- the step's slowest repeat against its fastest: the p95's ratio, and each container's CPU per
  request (k6's included) over the fastest's;
- each repeat: its p95, k6's throughput, the requests k6 dropped and those that failed, the
  service's longest collector pause where it reports one, D / P, A, F, the WAL's mean sync, and
  each container's CPU per request (its busy cores over k6's
  throughput, in ms, k6's own included), with its ratio to the step's fastest repeat (the
  lowest p95).

Run from the repository's root:

    python benchmarks/results/investigations/p5b_figures.py <tail-check files>
"""
import json
import math
import statistics
import sys


def postgres(run):
    return run.get('postgres') or {}


def database(run):
    return postgres(run).get('database') or {}


def calls(run, kind=None):
    return sum(s['calls'] for s in postgres(run).get('statements', []) if kind is None or s.get('kind') == kind)


def executor_mean(run):
    entries = [s for s in postgres(run).get('statements', []) if s.get('kind') == 'read']
    count = sum(s['calls'] for s in entries)
    return sum(s['calls'] * s['meanExecMs'] for s in entries) / count if count else None


def executor_max(run):
    entries = [s for s in postgres(run).get('statements', []) if s.get('kind') == 'read']
    return max(s['maxExecMs'] for s in entries) if entries else None


def timing(run, name, figure):
    return (((run.get('server') or {}).get('timings') or {}).get(name) or {}).get(figure)


def container(run, name, figure):
    return (((run.get('resources') or {}).get('containers') or {}).get(name) or {}).get(figure)


def active_per_statement(run):
    active, total = database(run).get('activeMs'), calls(run)
    return active / total if active is not None and total else None


def bound(run):
    active, reads, d = database(run).get('activeMs'), calls(run, 'read'), timing(run, 'db_read', 'p95')
    if active is None or not reads or not d:
        return None
    return min(1.0, (active / reads) / (d / 2))


def outside_share(run):
    share = bound(run)
    return None if share is None else max(0.0, 1 - share / 0.05)


def commits_over_statements(run):
    commits, total = database(run).get('commits'), calls(run)
    return commits / total if commits is not None and total else None


def wal_sync(run):
    wal = postgres(run).get('wal') or {}
    return wal['syncMs'] / wal['syncs'] if wal.get('syncs') else None


def reads_over_p95(run):
    d = timing(run, 'db_read', 'p95')
    return d / run['p95'] if d is not None and run.get('p95') else None


def cpus(cpuset):
    count = 0
    for part in cpuset.split(','):
        low, _, high = part.partition('-')
        count += int(high or low) - int(low) + 1
    return count


def erlang_c(cores, servers):
    """Erlang's C formula: the chance a task waits for a CPU in an M/M/c queue, or None."""
    if cores is None or cores >= servers:
        return None
    term, below = 1.0, 0.0
    for k in range(servers):
        below += term
        term *= cores / (k + 1)
    waiting = term / (1 - cores / servers)
    return waiting / (below + waiting)


def queue_share(cores, servers):
    """The share of the time more tasks are ready than CPUs, in that queue."""
    chance = erlang_c(cores, servers)
    return None if chance is None else chance * cores / servers


def spread_queue_share(cores, servers):
    """That queue's cpu.pressure "some", its waiting tasks spread one per CPU: the kernel
    averages "some" over the CPUs, so k waiting tasks on c busy CPUs count min(k, c)/c."""
    chance = erlang_c(cores, servers)
    if chance is None:
        return None
    rho = cores / servers
    spread_waiting = sum(k * rho ** k * (1 - rho) for k in range(1, servers)) + servers * rho ** servers
    return chance * spread_waiting / servers


def burst_ms(run, cores):
    return cores / run['throughputRps'] * 1000 if cores is not None and run.get('throughputRps') else None


def queue_wait(run, cores, servers):
    """That queue's mean wait in ms for a request whose CPU there is one burst."""
    chance, burst = erlang_c(cores, servers), burst_ms(run, cores)
    return None if chance is None or burst is None else chance * burst / (servers - cores)


def queue_wait_p95(run, cores, servers):
    """That queue's 95th-percentile wait in ms: P(W > t) = C exp(-(c - a) t / s)."""
    chance, burst = erlang_c(cores, servers), burst_ms(run, cores)
    if chance is None or burst is None:
        return None
    return burst / (servers - cores) * math.log(chance / 0.05) if chance > 0.05 else 0.0


def ratio(top, bottom):
    return top / bottom if top is not None and bottom else None


def median(values):
    values = [v for v in values if v is not None]
    return statistics.median(values) if values else None


def spread(values):
    values = [v for v in values if v is not None]
    if not values:
        return '-'
    return '%s [%s-%s]' % (fmt(statistics.median(values)), fmt(min(values)), fmt(max(values)))


def fmt(value):
    return '-' if value is None else '%.3g' % value


def percent(value):
    return '-' if value is None else '%+.1f%%' % (100 * (value - 1))


def difference(top, bottom):
    return top - bottom if top is not None and bottom is not None else None


def services(tail):
    return [name for name in tail['steps'][0]['runs'][0]['resources']['containers'] if name != 'postgres']


STEP_FIGURES = (
    ('P', lambda run: run.get('p95')),
    ('D', lambda run: timing(run, 'db_read', 'p95')),
    ('Dmed', lambda run: timing(run, 'db_read', 'median')),
    ('X', executor_mean),
    ('Xmax', executor_max),
    ('Qp', lambda run: container(run, 'postgres', 'cpuWaitShare')),
    ('PostgreSQL cores', lambda run: container(run, 'postgres', 'cores')),
    ('A', active_per_statement),
    ('F', bound),
    ('the slowest 5% mostly outside, at least', lambda run: outside_share(run)),
    ('commits over statements', commits_over_statements),
    ('WAL sync ms', wal_sync),
    ('writes p95', lambda run: timing(run, 'db_write', 'p95')),
    ('handler p95', lambda run: timing(run, 'handler', 'p95')),
    ('own p95', lambda run: timing(run, 'own', 'p95')),
)


def step_report(runs):
    for name, figure in STEP_FIGURES:
        print('    %s: %s' % (name, spread([figure(run) for run in runs])))
    p = median([run.get('p95') for run in runs])
    d = median([timing(run, 'db_read', 'p95') for run in runs])
    dmed = median([timing(run, 'db_read', 'median') for run in runs])
    x = median([executor_mean(run) for run in runs])
    xmax = median([executor_max(run) for run in runs])
    writes = median([timing(run, 'db_write', 'p95') for run in runs])
    print('    from the medians: D - Xmax %s, Dmed - X %s, D/P %s, writes D/P %s, X/Dmed %s' % (
        fmt(difference(d, xmax)), fmt(difference(dmed, x)), fmt(ratio(d, p)), fmt(ratio(writes, p)),
        fmt(ratio(x, dmed))))


def queue_report(tail, runs, name):
    servers = cpus(tail['environment']['cpusets'][name])
    cores = [container(run, name, 'cores') for run in runs]
    shares = [queue_share(core, servers) for core in cores]
    spread_shares = [spread_queue_share(core, servers) for core in cores]
    waits = [container(run, name, 'cpuWaitShare') for run in runs]
    print('    Q %s: %s; its cores %s of %d; the plain queue\'s share %s (Q over it %s; over its share '
          'as cpu.pressure averages it, waiters spread one per CPU, %s); its wait, mean %s ms, p95 %s ms' % (
              name, spread(waits), spread(cores), servers, spread(shares),
              spread([ratio(w, s) for w, s in zip(waits, shares)]),
              spread([ratio(w, s) for w, s in zip(waits, spread_shares)]),
              spread([queue_wait(run, core, servers) for run, core in zip(runs, cores)]),
              spread([queue_wait_p95(run, core, servers) for run, core in zip(runs, cores)])))


def cpu_per_request(run, name):
    cores = run.get('k6Cores') if name == 'k6' else container(run, name, 'cores')
    return burst_ms(run, cores)


def interpolate(points, load):
    points = sorted(point for point in points if point[1] is not None)
    for (low, low_value), (high, high_value) in zip(points, points[1:]):
        if low <= load <= high and high > low:
            return low_value + (high_value - low_value) * (load - low) / (high - low)
    return None


def committed_report(committed, step, runs, names):
    cells = []
    for name in names + ['postgres']:
        now = median([cpu_per_request(run, name) for run in runs])
        then = interpolate([(s['offeredRps'], median([cpu_per_request(run, name) for run in s['runs']]))
                            for s in committed['steps']], step['offeredRps'])
        cells.append('%s %s' % (name, percent(ratio(now, then))))
    print('    CPU per request against the committed run (%s): %s' % (committed['at'], ', '.join(cells)))


def slowest_report(runs, names):
    fastest, slowest = min(runs, key=lambda run: run['p95']), max(runs, key=lambda run: run['p95'])
    cells = ['%s %s' % (name, percent(ratio(cpu_per_request(slowest, name), cpu_per_request(fastest, name))))
             for name in names + ['postgres', 'k6']]
    print("    the slowest repeat: p95 %s times the fastest's; CPU per request against the fastest's %s" % (
        fmt(ratio(slowest['p95'], fastest['p95'])), ', '.join(cells)))


def repeat_report(runs, names):
    fastest = min(runs, key=lambda run: run['p95'])
    for run in runs:
        cells = ['%s %s (%s)' % (name, fmt(cpu_per_request(run, name)),
                                 percent(ratio(cpu_per_request(run, name), cpu_per_request(fastest, name))))
                 for name in names + ['postgres', 'k6']]
        print('    a repeat: p95 %s ms, throughput %s req/s, dropped %d, failed %d; longest pause %s ms; D/P %s; '
              'A %s; F %s; WAL sync %s ms; CPU per request (ms, against the fastest repeat) %s' % (
                  fmt(run['p95']), '%.0f' % run['throughputRps'], run.get('dropped') or 0, run.get('failed') or 0,
                  fmt(((run.get('server') or {}).get('gc') or {}).get('maxMs')), fmt(reads_over_p95(run)),
                  fmt(active_per_statement(run)), fmt(bound(run)), fmt(wal_sync(run)), ', '.join(cells)))


def report(path):
    with open(path, encoding='utf-8') as file:
        tail = json.load(file)
    with open('benchmarks/results/%s/measured.json' % tail['experiment'], encoding='utf-8') as file:
        committed = json.load(file)
    names = services(tail)
    print('%s (knee %s req/s; services %s; cpusets %s)' % (
        tail['experiment'], tail['knee']['measuredRps'], ', '.join(names), tail['environment'].get('cpusets')))
    for share, step in zip(tail['knee']['fractions'], tail['steps']):
        runs = [run for run in step['runs'] if run.get('postgres')]
        print('  %.2f of the knee (%d repeats with PostgreSQL):' % (share, len(runs)))
        step_report(runs)
        for name in names + ['postgres']:
            queue_report(tail, runs, name)
        committed_report(committed, step, runs, names)
        slowest_report(runs, names)
        repeat_report(runs, names)
    print()


for argument in sys.argv[1:]:
    report(argument)
