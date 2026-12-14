r"""P5e-b's decision rules (docs/accuracy-program.md, P5), applied to P5d's tail-check files and the
model's resimulated kept runs.

Written with the rules, before the model's CPU queues were asked for on P5d's five experiments.
For each container P5d judged, in each repeat of P5d's checks:
- L: its threads' mean number waiting for a CPU, W * X / 1000, from P5d's W (p5d_analysis.py,
  milliseconds per request) and k6's throughput X in the repeat (requests a second);
- Qm: the model's CPU queue at the same busy cores. Each simulated step of the experiment's
  latest kept run (the check whose `results` is the experiment itself) gives the container's part
  (ContainerNodes: a service is `api` or `gateway`, PostgreSQL is `db`) its busy cores and its CPU
  queue, the mean number of pieces of its CPU work waiting for a free executor (ADR-0133). Qm is
  that queue interpolated linearly at the repeat's busy cores, between the two steps that bracket
  them, over the steps from the lowest load while the part's busy cores rise and the model keeps
  up (its throughput within 1% of the offered load). A repeat outside them is not compared;
- G = L / Qm, how many times the model's queue the threads' was: infinite where Qm is 0 to the
  report's four decimals and L is not, and not compared where both are 0.

H10, the model's CPU queue holds far fewer waiting than the container's threads at the same busy
cores: in a repeat, supported at G >= 3, refuted at G <= 1.5, inconclusive between. The repeats
judged, the steps' majorities and the experiment's verdict are P5d's: at 0.75 and 0.9 of the knee,
on the repeats P5d judged, a step taking the verdict of most of its judged repeats (two of three,
or both of two) and not judged with fewer than two. Every other repeat is printed, marked with why
it is not judged, and Node.js's and Go's services are printed without a verdict.

It checks every experiment first, and stops with an error, judging nothing, unless each
experiment's latest kept run is in the label, its inputs name no host, each of its steps carries
the CPU queue of each judged container's part, and its inputs and each of its steps, `cpuQueues`
aside, are the reference label's check of the same calibration.

Run from the repository's root:

    python benchmarks/results/investigations/p5e_analysis.py \
        benchmarks/results/dev/1.6.4-law-cpu-queues benchmarks/results/dev/1.6.4-law \
        benchmarks/results/investigations/2026-12-04T16-*-tail.json \
        benchmarks/results/investigations/2026-12-04T17-*-tail.json
"""
import glob
import json
import math
import os
import sys

SUPPORTED, REFUTED = 3.0, 1.5
KEPT_UP = 0.01
NODES = {'api': 'api', 'api-java': 'api', 'api-go': 'api', 'api-python-wide': 'api', 'chain-api': 'api',
         'gateway': 'gateway', 'postgres': 'db'}
VERDICTS = ('supported', 'refuted', 'inconclusive')

# P5d's rules, as merged before its checks: imported with no files to judge
_ARGUMENTS, sys.argv = sys.argv, sys.argv[:1]
import p5d_analysis as p5d  # noqa: E402
sys.argv = _ARGUMENTS


def fail(message):
    sys.exit('p5e_analysis.py: ' + message)


def read(path):
    with open(path, encoding='utf-8') as file:
        return json.load(file)


def latest_check(folder, experiment):
    """The check of the experiment's latest kept run in a label's folder, and its file's name."""
    for path in sorted(glob.glob(os.path.join(folder, experiment, '*.json'))):
        check = read(path)
        if check.get('results') == experiment:
            return check, os.path.basename(path)
    fail('no check of %s\'s latest kept run in %s' % (experiment, folder))


def without_queues(step):
    return {key: value for key, value in step.items() if key != 'cpuQueues'}


def checked(label_folder, reference_folder, experiment):
    """The latest kept run's check, once it is shown to be the reference's with its CPU queues."""
    check, name = latest_check(label_folder, experiment)
    if 'host' in (check.get('inputs') or {}):
        fail('%s\'s check %s was simulated on the host' % (experiment, name))
    reference_path = os.path.join(reference_folder, experiment, name)
    if not os.path.exists(reference_path):
        fail('no reference check %s' % reference_path)
    reference = read(reference_path)
    if check.get('inputs') != reference.get('inputs') or len(check['steps']) != len(reference['steps']):
        fail('%s\'s check %s has other inputs or steps than %s' % (experiment, name, reference_path))
    needed = {NODES[container] for container in p5d.JUDGED.get(experiment, ())}
    for step, recorded in zip(check['steps'], reference['steps']):
        queues = step.get('cpuQueues') or {}
        if not needed <= set(queues):
            fail('%s\'s step at %s req/s lacks the CPU queue of %s' % (experiment, step['offeredRps'],
                                                                       ', '.join(sorted(needed - set(queues)))))
        if without_queues(step) != recorded:
            fail('%s\'s step at %s req/s differs from %s' % (experiment, step['offeredRps'], reference_path))
    return check, name


def model_steps(check, node):
    """The part's (offered, busy cores, CPU queue) from the lowest load, while its busy cores rise
    and the model keeps up."""
    rising = []
    for step in sorted(check['steps'], key=lambda each: each['offeredRps']):
        busy = (step.get('resources', {}).get(node) or {}).get('cores')
        queue = (step.get('cpuQueues') or {}).get(node)
        offered, throughput = step['offeredRps'], step.get('throughputRps') or 0
        if busy is None or queue is None or abs(throughput - offered) > KEPT_UP * offered:
            break
        if rising and busy <= rising[-1][1]:
            break
        rising.append((offered, busy, queue))
    return rising


def model_queue(steps, busy):
    """The model's CPU queue at those busy cores, or None outside its steps."""
    for (_, low_busy, low_queue), (_, high_busy, high_queue) in zip(steps, steps[1:]):
        if low_busy <= busy <= high_busy:
            return low_queue + (high_queue - low_queue) * (busy - low_busy) / (high_busy - low_busy)
    return None


def fmt(value):
    if value is None:
        return '-'
    return 'inf' if value == math.inf else '%.3g' % value


def mark_of(at_point, judged, why, modelled, gap):
    if not judged:
        return 'reported'
    if not at_point:
        return 'not judged: not at 0.75 or 0.9 of the knee'
    if why is not None:
        return 'not judged: ' + why
    if modelled is None:
        return "not compared: its busy cores are outside the model's steps"
    if gap is None:
        return 'not compared: neither queue holds any work'
    if gap >= SUPPORTED:
        return 'supported'
    return 'refuted' if gap <= REFUTED else 'inconclusive'


def repeat_report(run, container, servers, steps, judged, at_point):
    """Prints a repeat's figures; returns its mark."""
    row, why = p5d.repeat_figures(run, container, servers)
    if row is None:
        print('    a repeat: %s' % why)
        return why
    busy = p5d.container_figure(run, container, 'cores')
    waiting = row['W'] * (run.get('throughputRps') or 0) / 1000
    modelled = model_queue(steps, busy) if busy is not None else None
    if modelled is None:
        gap = None
    elif modelled == 0:
        gap = math.inf if waiting > 0 else None
    else:
        gap = waiting / modelled
    mark = mark_of(at_point, judged, why, modelled, gap)
    print('    a repeat: %s; W %s, L %s, Qm %s, G %s, busy cores %s' % (mark, fmt(row['W']), fmt(waiting),
                                                                         fmt(modelled), fmt(gap), fmt(busy)))
    return mark


def container_report(tail, container, judged, check):
    node = NODES.get(container)
    steps = model_steps(check, node) if node else []
    print("  %s, the model's %s: %s" % (container, node, ', '.join(
        '%s req/s at %s cores, Q %s' % (offered, fmt(busy), fmt(queue)) for offered, busy, queue in steps)
        or 'no steps'))
    cpuset = (tail['environment'].get('cpusets') or {}).get(container)
    servers = p5d.cpus(cpuset) if cpuset else None
    at = {}
    for step in tail['steps']:
        share = round(step['offeredRps'] / tail['knee']['measuredRps'], 2)
        at_point = share in p5d.POINTS
        print('  %s at %.2f of the knee:' % (container, share))
        marks = [repeat_report(run, container, servers, steps, judged, at_point) for run in step['runs']]
        if at_point and judged:
            verdicts = [mark for mark in marks if mark in VERDICTS]
            at[share] = (p5d.most(verdicts) or 'inconclusive') if len(verdicts) >= 2 else 'not judged'
            print('    the step: %s' % at[share])
    return at


def judge(path, tail, check, name):
    experiment = tail['experiment']
    print('%s (knee %s req/s; %s; the model: %s)' % (experiment, tail['knee']['measuredRps'], path, name))
    for container in p5d.containers(tail, experiment):
        judged = container in p5d.JUDGED.get(experiment, ())
        at = container_report(tail, container, judged, check)
        print('  H10 %s: %s' % (container, p5d.overall(at) if judged else 'reported only (its runtime queues '
                                                                          "out of the kernel's sight)"))
    print()


if __name__ == '__main__':
    if len(sys.argv) < 4:
        fail('give the label folder, the reference label folder and the tail-check files')
    tails = [read(path) for path in sys.argv[3:]]
    # every experiment's check is checked before any is judged, so a bad one stops them all
    checks = [checked(sys.argv[1], sys.argv[2], tail['experiment']) for tail in tails]
    for path, tail, (check, name) in zip(sys.argv[3:], tails, checks):
        judge(path, tail, check, name)
