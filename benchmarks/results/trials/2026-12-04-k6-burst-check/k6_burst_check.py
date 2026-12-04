"""k6 at a bursty experiment's peaks, on a spent stack that gives it the same CPUs (ADR-0128, ADR-0129).

ADR-0128 asks for a bursty experiment's peak, not its mean, to be checked against k6's limit
before it is registered. pg-bursty sends pg-mixed's traffic in a 5 s square wave at 1.5 and 0.5
times the mean, with k6 on CPUs 0,1,6,7; at a step that meets the objective its peaks reach 1.5
times its knee, expected no higher than pg-mixed's (4,934 req/s at the most), so about 7,400
req/s. This sends the same wave (load.js's BURST=5:1.5, the virtual users Traffic gives its peak)
to go-mixed's stack's health endpoint, which does no work, so that the service's latency holds no
virtual user and whatever k6 drops is k6's own. It reads what the harness reads of a measured
window: k6's busy cores from its container's cgroup, 2 s into the window to 2 s before its end
(K6Cpu), the share of that time its tasks waited for a CPU (its cgroup's cpu.pressure, as
k6CpuWaitShare), and from its summary the requests sent, dropped and failed and the latency
(K6Measured). k6's busy cores are also kept every half second, which shows the wave it sent.
Nothing here calibrates or measures a held-out experiment.

Run from the repository's root with go-mixed's stack up
(`./gradlew :archsim-benchmarks:run --args="smoke go-mixed --keep"`):

    python benchmarks/results/trials/2026-12-04-k6-burst-check/k6_burst_check.py
"""
import datetime
import json
import math
import os
import subprocess
import time
from pathlib import Path

HERE = Path(__file__).parent
COMPOSE = ["docker", "compose", "-f", "benchmarks/compose.yaml"]
SUMMARIES = Path("benchmarks/results/.k6")
MEANS = [4000, 5000, 6000]
REPEATS = 2
PERIOD_S = 5  # pg-bursty's burst
FACTOR = 1.5
WARMUP_S = 5  # Protocol.WARMUP_S
DURATION_S = 20  # Protocol.DURATION_S
TIMEOUT_MS = 2000  # Protocol.TIMEOUT_MS
MARGIN_S = 2.0  # K6Cpu.MARGIN_S
SAMPLE_S = 0.5
TRAFFIC = {"TARGET": "http://api-go:8080", "MIX": "health:1"}
K6_CPUS = "0,1,6,7"


def virtual_users(peak):
    """Traffic.virtualUsers at a burst's peak: a quarter of a second of arrivals, or the whole
    timeout's up to 1,000, and fifty more; 3,000 at most."""
    cover = math.ceil(peak * 0.25)
    whole_timeout = math.ceil(peak * TIMEOUT_MS / 1000)
    return min(max(cover, min(whole_timeout, 1000)) + 50, 3000)


def k6_container():
    for _ in range(75):
        found = subprocess.run(["docker", "ps", "-q", "--filter", "name=archsim-bench-k6-run"],
                               capture_output=True, text=True).stdout.split()
        if found:
            return found[0]
        time.sleep(0.2)
    return None


def reading(container):
    """k6's CPU time and the time its tasks waited for a CPU, both in microseconds."""
    done = subprocess.run(["docker", "exec", container, "cat", "/sys/fs/cgroup/cpu.stat",
                           "/sys/fs/cgroup/cpu.pressure"], capture_output=True, text=True)
    usage, waited = None, None
    for line in done.stdout.splitlines():
        if line.startswith("usage_usec "):
            usage = int(line.split()[1])
        if line.startswith("some "):
            waited = int(line.rsplit("total=", 1)[1])
    return (usage, waited) if usage is not None else None


def nearest(samples, at):
    return min(samples, key=lambda sample: abs(sample[0] - at))


def window(samples):
    """k6's busy cores and CPU wait share over the measured window: the run's last DURATION_S
    seconds, read 2 s in and 2 s before their end."""
    if len(samples) < 3:
        return None, None
    end = samples[-1][0]
    first, last = nearest(samples, end - DURATION_S + MARGIN_S), nearest(samples, end - MARGIN_S)
    seconds = last[0] - first[0]
    if seconds <= 0:
        return None, None
    cores = round((last[1] - first[1]) / 1e6 / seconds, 4)
    waited = None
    if first[2] is not None and last[2] is not None:
        waited = round((last[2] - first[2]) / 1e6 / seconds, 4)
    return cores, waited


def series(samples):
    """k6's busy cores between consecutive samples of the measured window, with the seconds since
    the window's start (the run's last DURATION_S seconds)."""
    end = samples[-1][0]
    start = end - DURATION_S
    points = []
    for earlier, later in zip(samples, samples[1:]):
        if earlier[0] >= start and later[0] > earlier[0]:
            points.append([round((later[0] + earlier[0]) / 2 - start, 2),
                           round((later[1] - earlier[1]) / 1e6 / (later[0] - earlier[0]), 3)])
    return points


def run(mean, repeat):
    name = f"k6burst-{mean}-{repeat}"
    peak = FACTOR * mean
    environment = dict(TRAFFIC, RATE=str(mean), WARMUP_S=str(WARMUP_S), DURATION_S=str(DURATION_S),
                       TIMEOUT_MS=str(TIMEOUT_MS), VUS=str(virtual_users(peak)),
                       BURST=f"{PERIOD_S}:{FACTOR:g}", OUT=name)
    arguments = [part for key, value in environment.items() for part in ("-e", f"{key}={value}")]
    process = subprocess.Popen(COMPOSE + ["--profile", "load", "run", "--rm", *arguments, "k6", "run", "-q",
                                          "/scripts/load.js"],
                               env=dict(os.environ, BENCH_CPUS_K6=K6_CPUS),
                               stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True)
    container = k6_container()
    samples = []
    while process.poll() is None and container:
        read = reading(container)
        if read is not None:
            samples.append((time.monotonic(), read[0], read[1]))
        time.sleep(SAMPLE_S)
    process.wait()
    cores, waited = window(samples)
    metrics = json.loads((SUMMARIES / f"{name}.json").read_text(encoding="utf-8"))

    def values(metric):
        return metrics.get(metric, {}).get("values", {})

    sent = int(values("http_reqs{scenario:measure}").get("count", 0))
    dropped = int(values("dropped_iterations{scenario:measure}").get("count", 0))
    failed = int(values("http_req_failed{scenario:measure}").get("passes", 0))
    latency = values("http_req_duration{scenario:measure,expected_response:true}")
    return {"meanRps": mean, "peakRps": peak, "repeat": repeat, "virtualUsers": virtual_users(peak),
            "k6Cores": cores, "k6CpuWaitShare": waited, "expected": mean * DURATION_S, "sent": sent,
            "dropped": dropped, "droppedShare": round(dropped / (sent + dropped), 4) if sent + dropped else None,
            "failed": failed, "p50Ms": latency.get("med"), "p95Ms": latency.get("p(95)"),
            "p99Ms": latency.get("p(99)"), "samples": len(samples),
            "k6CoresEveryHalfSecond": series(samples) if len(samples) >= 2 else []}


def main():
    at = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    steps = []
    for mean in MEANS:
        for repeat in range(1, REPEATS + 1):
            step = run(mean, repeat)
            steps.append(step)
            print(json.dumps({key: value for key, value in step.items() if key != "k6CoresEveryHalfSecond"}))
            time.sleep(5)
    record = {"at": at, "stack": "go-mixed", "traffic": TRAFFIC, "burst": {"periodS": PERIOD_S, "factor": FACTOR},
              "k6Cpus": K6_CPUS, "warmupS": WARMUP_S, "durationS": DURATION_S, "steps": steps}
    (HERE / "k6-burst-check.json").write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")


main()
