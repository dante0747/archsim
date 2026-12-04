"""P5b's decision rules (docs/accuracy-program.md, P5), applied to tail-check files.

Written before P5b's checks ran, as the rules were. For each file it judges, at 0.9 of the knee
and at the knee:
- H6, a read's tail outside PostgreSQL's executor: in each repeat, supported when its longest
  executor run took at most half its reads' p95, or when 4(sigma^2 + X^2) <= 0.01 D^2 (Markov);
  the step takes most of its repeats' verdicts, and H6 is never refuted. Not judged on chain;
- H7, the executor slowing with the load: the step's median X against half the knee's, supported
  at 1.5 times or more, refuted at 1.2 times or less;
- H8, PostgreSQL's tasks waiting for a CPU: P3's H2 thresholds on its container's cpuWaitShare.
Both points agreeing give the experiment's verdict; disagreeing, it reads as load-dependent.

Run from the repository's root:

    python benchmarks/results/investigations/p5b_analysis.py <tail-check files>
"""
import json
import statistics
import sys

HALF, NINE_TENTHS, KNEE = 0.5, 0.9, 1.0


def reads(run):
    """The repeat's executor time on reads, its entries pooled: (calls, X, E[T^2], Xmax), or None."""
    entries = [s for s in (run.get('postgres') or {}).get('statements', []) if s.get('kind') == 'read']
    calls = sum(s['calls'] for s in entries)
    if not entries or calls <= 0:
        return None
    mean = sum(s['calls'] * s['meanExecMs'] for s in entries) / calls
    square = sum(s['calls'] * (s['stddevExecMs'] ** 2 + s['meanExecMs'] ** 2) for s in entries) / calls
    return calls, mean, square, max(s['maxExecMs'] for s in entries)


def h6_in_repeat(run):
    """'supported' or 'inconclusive' for one repeat, with the condition that held, or None."""
    executor = reads(run)
    timing = ((run.get('server') or {}).get('timings') or {}).get('db_read')
    if executor is None or not timing or not timing.get('p95'):
        return None
    _, mean, square, longest = executor
    d = timing['p95']
    if longest <= d / 2:
        return 'supported', 'longest'
    if 4 * square <= 0.01 * d * d:
        return 'supported', 'markov'
    return 'inconclusive', None


def with_postgres(step):
    return [run for run in step['runs'] if run.get('postgres')]


def median(values):
    values = [v for v in values if v is not None]
    return statistics.median(values) if values else None


def step_figures(step):
    runs = with_postgres(step)
    figures = {'repeats': len(runs), 'P': median([r.get('p95') for r in step['runs']])}
    if len(runs) < 2:
        return figures
    figures['X'] = median([reads(r)[1] if reads(r) else None for r in runs])
    figures['Xmax'] = median([reads(r)[3] if reads(r) else None for r in runs])
    figures['Qp'] = median([((r.get('resources') or {}).get('containers') or {}).get('postgres', {})
                            .get('cpuWaitShare') for r in runs])
    timings = [((r.get('server') or {}).get('timings') or {}) for r in runs]
    figures['D'] = median([t.get('db_read', {}).get('p95') for t in timings])
    figures['Dmed'] = median([t.get('db_read', {}).get('median') for t in timings])
    figures['Dwrite'] = median([t.get('db_write', {}).get('p95') for t in timings])
    verdicts = [h6_in_repeat(r) for r in runs]
    verdicts = [v for v in verdicts if v is not None]
    if len(verdicts) >= 2:
        supported = [v for v in verdicts if v[0] == 'supported']
        figures['H6'] = 'supported' if len(supported) * 2 > len(verdicts) else 'inconclusive'
        figures['H6 by'] = sorted({v[1] for v in supported})
    return figures


def h7(at, half):
    if at.get('X') is None or half.get('X') is None:
        return 'not judged'
    if at['X'] >= 1.5 * half['X']:
        return 'supported'
    return 'refuted' if at['X'] <= 1.2 * half['X'] else 'inconclusive'


def h8(at, half):
    if at.get('Qp') is None:
        return 'not judged'
    if at['Qp'] >= 0.10 and half.get('Qp') is not None and at['Qp'] > half['Qp']:
        return 'supported'
    return 'refuted' if at['Qp'] < 0.02 else 'inconclusive'


def overall(first, second):
    return first if first == second else 'load-dependent (0.9: %s, knee: %s)' % (first, second)


def judge(path):
    tail = json.load(open(path, encoding='utf-8'))
    experiment = tail['experiment']
    shares = tail['knee']['fractions']
    by_share = {share: step_figures(step) for share, step in zip(shares, tail['steps'])}
    half, nine, knee = by_share[HALF], by_share[NINE_TENTHS], by_share[KNEE]
    print('%s (knee %s req/s, %s)' % (experiment, tail['knee']['measuredRps'], path))
    for share, f in by_share.items():
        print('  %.2f: repeats with PostgreSQL %d; P %s; D %s, Dmed %s; X %s, Xmax %s; Qp %s; H6 %s %s; '
              'D/P %s; writes D/P %s; X/Dmed %s' % (
                  share, f['repeats'], fmt(f.get('P')), fmt(f.get('D')), fmt(f.get('Dmed')), fmt(f.get('X')),
                  fmt(f.get('Xmax')), fmt(f.get('Qp')), f.get('H6', '-'), f.get('H6 by', ''),
                  ratio(f.get('D'), f.get('P')), ratio(f.get('Dwrite'), f.get('P')), ratio(f.get('X'), f.get('Dmed'))))
    if experiment == 'chain':
        print('  H6: not judged (the gateway times no call to PostgreSQL)')
    else:
        print('  H6: %s' % overall(nine.get('H6', 'not judged'), knee.get('H6', 'not judged')))
    print('  H7: %s' % overall(h7(nine, half), h7(knee, half)))
    print('  H8: %s' % overall(h8(nine, half), h8(knee, half)))
    for name, at in (('0.9', nine), ('knee', knee)):
        if h8(at, half) == 'supported' and h7(at, half) == 'supported':
            print('  at %s: H8 supported with H7, so H7\'s rise is not read as PostgreSQL\'s own contention' % name)
    print()


def fmt(value):
    return '-' if value is None else ('%.4g' % value)


def ratio(top, bottom):
    return '-' if top is None or not bottom else '%.2f' % (top / bottom)


for argument in sys.argv[1:]:
    judge(argument)
