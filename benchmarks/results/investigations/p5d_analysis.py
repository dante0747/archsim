"""P5d's decision rules (docs/accuracy-program.md, P5), applied to tail-check files.

Written with the rules, before P5d's checks ran. For each container whose threads' waits the
kernel sees (java-mixed's and python-wide's services, and PostgreSQL on every stack), at 0.75 and
0.9 of the knee:
- a repeat is judged where it kept up (no request dropped or failed), where the container's CPU
  per request over the readings is within 10% of its busy cores over k6's throughput in the
  window, and where the service's handler p95 is not above k6's;
- W: its threads' wait for a CPU per request, `threads.<container>.waitMs` over the requests the
  service served between the readings (`server.timings.handler.count`);
- M: a plain queue's mean wait per request at the same busy cores, C·s/(c - a): c the
  container's cpuset CPUs, a its busy cores in the window, s = a over k6's throughput, C
  Erlang's C formula; not defined where a >= c;
- R = W / M.

H9, the threads wait for a CPU more, in total, than a plain queue at the same busy cores: in a
repeat, supported at R >= 3, refuted at R <= 1.5, inconclusive between. A step takes the verdict
of most of its judged repeats (two of three, or both of two); with fewer than two it is not
judged. Both points judged and agreeing give the verdict; disagreeing, load-dependent; one
judged alone gives its own, for that load only. At a step, W is above P/40 (D/40 on PostgreSQL
where the service times its reads) when it is in most of its judged repeats, and not otherwise.

Printed beside the verdicts, not judged: S, the container's cpuWaitShare over a plain queue's
with its waiting tasks spread one per CPU, (1/c)·sum over k >= 1 of min(k, c)·C(1 - rho)rho^k;
and every repeat's figures, the ones not judged marked with why. Node.js's and Go's services
queue in their runtimes, out of the kernel's sight: their figures are printed without a verdict.

Run from the repository's root:

    python benchmarks/results/investigations/p5d_analysis.py <tail-check files>
"""
import json
import sys

POINTS = (0.75, 0.9)
SUPPORTED, REFUTED = 3.0, 1.5
AGREEMENT = 0.10
P95_SHARE = 40
JUDGED = {
    'java-mixed': ('api-java', 'postgres'),
    'python-wide': ('api-python-wide', 'postgres'),
    'pg-mixed': ('postgres',),
    'go-mixed': ('postgres',),
    'chain': ('postgres',),
}


def cpus(cpuset):
    count = 0
    for part in cpuset.split(','):
        low, _, high = part.partition('-')
        count += int(high or low) - int(low) + 1
    return count


def erlang_c(load, servers):
    """Erlang's C formula: the chance a task waits in an M/M/c queue at that load, or None."""
    if load is None or load >= servers:
        return None
    term, below = 1.0, 0.0
    for k in range(servers):
        below += term
        term *= load / (k + 1)
    waiting = term / (1 - load / servers)
    return waiting / (below + waiting)


def spread_share(chance, load, servers):
    """A plain queue's cpu.pressure "some" share with its waiting tasks spread one per CPU."""
    rho = load / servers
    crowded = sum(k * rho ** k * (1 - rho) for k in range(1, servers)) + servers * rho ** servers
    return chance * crowded / servers


def timing(run, name, figure):
    return (((run.get('server') or {}).get('timings') or {}).get(name) or {}).get(figure)


def container_figure(run, container, figure):
    return (((run.get('resources') or {}).get('containers') or {}).get(container) or {}).get(figure)


def against_p95(wait, run, container):
    """W over a fortieth of the p95 it is held against: D on PostgreSQL where timed, else P."""
    reads = timing(run, 'db_read', 'p95') if container == 'postgres' else None
    p95 = reads if reads else run.get('p95')
    return wait / (p95 / P95_SHARE) if p95 else None


def repeat_figures(run, container, servers):
    """The repeat's figures for a container, and why it is not judged (None when it is)."""
    waits = (run.get('threads') or {}).get(container)
    served = timing(run, 'handler', 'count')
    if not waits or not served:
        return None, 'no thread figures'
    wait = waits['waitMs'] / served
    row = {'W': wait, 'M': None, 'R': None, 'S': None, 'W over a fortieth of the p95': against_p95(wait, run, container),
           'runs per request': waits['runs'] / served,
           'wait per run': waits['waitMs'] / waits['runs'] if waits['runs'] else None,
           'started': waits.get('started'), 'ended': waits.get('ended'),
           'CPU per request, readings over window': None}
    busy, throughput = container_figure(run, container, 'cores'), run.get('throughputRps')
    if busy is None or not throughput or servers is None:
        return row, 'no busy cores or cpuset'
    chance = erlang_c(busy, servers)
    if chance is None:
        return row, 'busy cores at or above its CPUs'
    cpu_ms = busy / throughput * 1000
    row['M'] = chance * cpu_ms / (servers - busy)
    row['R'] = wait / row['M'] if row['M'] > 0 else None
    share = container_figure(run, container, 'cpuWaitShare')
    plain_share = spread_share(chance, busy, servers)
    row['S'] = share / plain_share if share is not None and plain_share > 0 else None
    row['CPU per request, readings over window'] = (waits['runMs'] / served) / cpu_ms
    return row, why_not_judged(run, row)


def why_not_judged(run, row):
    if 'dropped' not in run or run.get('dropped') or run.get('failed'):
        return 'it did not keep up'
    if abs(row['CPU per request, readings over window'] - 1) > AGREEMENT:
        return 'its readings and its window disagree'
    handler, p95 = timing(run, 'handler', 'p95'), run.get('p95')
    if handler is None or p95 is None or handler > p95:
        return 'its warm-up was slower than its window'
    if row['R'] is None:
        return 'no plain queue to hold it against'
    return None


def repeat_verdict(row):
    if row['R'] >= SUPPORTED:
        return 'supported'
    return 'refuted' if row['R'] <= REFUTED else 'inconclusive'


def most(values):
    """The value most of them share (two of three, or both of two), else None."""
    for value in set(values):
        if values.count(value) * 2 > len(values):
            return value
    return None


def overall(at):
    judged = [(point, verdict) for point, verdict in at.items() if verdict != 'not judged']
    if not judged:
        return 'not judged'
    if len(judged) == 1:
        return '%s (%s alone, for that load only)' % (judged[0][1], judged[0][0])
    (first_point, first), (second_point, second) = judged
    return first if first == second else 'load-dependent (%s: %s, %s: %s)' % (
        first_point, first, second_point, second)


def fmt(value):
    return '-' if value is None else '%.3g' % value


def containers(tail, experiment):
    named = list(JUDGED.get(experiment, ()))
    for step in tail['steps']:
        for run in step['runs']:
            for source in ((run.get('resources') or {}).get('containers') or {}, run.get('threads') or {}):
                named += [name for name in source if name not in named]
    return named


def step_report(step, container, servers, judged):
    """Prints the step's repeats; returns its verdict and whether W is above P/40 at it."""
    verdicts, above = [], []
    for run in step['runs']:
        row, why = repeat_figures(run, container, servers)
        if row is None:
            print('    a repeat: %s' % why)
            continue
        if not judged:
            mark = 'reported'
        elif why is not None:
            mark = 'not judged: ' + why
        else:
            mark = repeat_verdict(row)
            verdicts.append(mark)
            if row['W over a fortieth of the p95'] is not None:
                above.append(row['W over a fortieth of the p95'] > 1)
        print('    a repeat: %s; %s' % (mark, ', '.join('%s %s' % (key, fmt(value)) for key, value in row.items())))
    verdict = (most(verdicts) or 'inconclusive') if len(verdicts) >= 2 else 'not judged'
    # above P/40 only where most judged repeats are; a tie is not above
    return verdict, (most(above) is True) if len(above) >= 2 else None


def container_report(tail, container, judged):
    cpuset = (tail['environment'].get('cpusets') or {}).get(container)
    servers = cpus(cpuset) if cpuset else None
    at = {}
    for step in tail['steps']:
        share = round(step['offeredRps'] / tail['knee']['measuredRps'], 2)
        print('  %s at %.2f of the knee:' % (container, share))
        verdict, above = step_report(step, container, servers, judged)
        if share in POINTS and judged:
            at[share] = verdict
            print('    the step: %s; W above a fortieth of the p95 in most judged repeats: %s' % (
                verdict, {True: 'yes', False: 'no', None: '-'}[above]))
    return at


def judge(path):
    with open(path, encoding='utf-8') as file:
        tail = json.load(file)
    experiment = tail['experiment']
    print('%s (knee %s req/s; %s)' % (experiment, tail['knee']['measuredRps'], path))
    for container in containers(tail, experiment):
        judged = container in JUDGED.get(experiment, ())
        at = container_report(tail, container, judged)
        print('  H9 %s: %s' % (container, overall(at) if judged else 'reported only (its runtime queues '
                                                                       "out of the kernel's sight)"))
    print()


for argument in sys.argv[1:]:
    judge(argument)
