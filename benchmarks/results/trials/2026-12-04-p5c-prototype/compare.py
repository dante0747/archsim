"""P5c's prototype (README.md): each kept run's knee error under development labels, side by side.

Run as the README shows; it prints each run's error by label and each label's median absolute error.
"""
import glob
import json
import os
import statistics
import sys

DEV = sys.argv[1]
LABELS = sys.argv[2].split(',')
EXPERIMENTS = sys.argv[3].split(',')


def knees(path):
    """A development check's measured and predicted knees, or (None, None) when there is none."""
    if not os.path.exists(path):
        return None, None
    with open(path, encoding='utf-8') as file:
        check = json.load(file)
    comparison = check.get('comparison') or {}
    measured = (comparison.get('measuredKnee') or {}).get('kneeRps')
    predicted = (comparison.get('predictedKnee') or {}).get('kneeRps')
    return measured, predicted


def short(label):
    return label.split('-', 1)[1]


for experiment in EXPERIMENTS:
    checks = sorted(os.path.basename(found) for found in glob.glob(os.path.join(DEV, LABELS[0], experiment, '*.json')))
    print(experiment)
    errors = {label: [] for label in LABELS}
    for name in checks:
        cells = []
        measured_knee = None
        for label in LABELS:
            measured, predicted = knees(os.path.join(DEV, label, experiment, name))
            measured_knee = measured_knee or measured
            if measured and predicted:
                error = predicted / measured - 1
                errors[label].append(abs(error))
                cells.append('%s %+.0f%%' % (short(label), 100 * error))
            else:
                cells.append('%s -' % short(label))
        print('  %s measured %s: %s' % (name[:16], measured_knee, ', '.join(cells)))
    print('  median |error|: ' + ', '.join('%s %.1f%% (n=%d)' % (short(label), 100 * statistics.median(values),
                                                                 len(values))
                                            for label, values in errors.items() if values))
