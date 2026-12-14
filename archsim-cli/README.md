# archsim-cli

The `archsim` command: the engine without a server or database.

```bash
./gradlew :archsim-cli:installDist
export PATH="$PWD/archsim-cli/build/install/archsim/bin:$PATH"   # archsim.bat on Windows
archsim run examples/queueing-lab.json
```

It runs on the Java 25 that `JAVA_HOME` names, else the `java` on the `PATH`. Output is UTF-8
whatever the console's encoding; on a Windows console with a legacy code page, run `chcp 65001`
first.

The lines it prints, its JSON and its exit codes are a contract that scripts and CI rely on
([ADR-0055](../docs/adr/0055-the-java-clis-output-contract.md)). Tests hold them to recorded cases,
word for word.

## Commands

| Command | What it does |
| --- | --- |
| `archsim validate FILE` | `VALID`, or `INVALID` and the design's issues. Exit 1 if invalid. |
| `archsim run FILE [--scenario ID] [--seed N] [--sampled] [--out FILE]` | Simulates a design: the summary line, how far to trust the run, its findings and digests. `--out` writes the full report. |
| `archsim compare FILE [--a ID] [--b ID]` | Simulates two scenarios (`base` is the design as drawn) and prints what changed and why the runs may differ. |
| `archsim analyze FILE [--scenario ID]` | Auto sizes, cost, design review, technology tiers, inputs, instant estimate and confidence, as JSON, without simulating. |
| `archsim calibrate prometheus FILE --map FILE (--url URL \| --recorded FILE) [--range START/END] [--step S] [--record FILE] [--no-replay] [-o FILE]` | Sets a design's inputs from Prometheus range queries ([calibration](../docs/calibration.md)). |
| `archsim calibrate otlp FILE --traces FILE [--map FILE] [-o FILE]` | Sets a design's inputs from an OpenTelemetry trace export (OTLP JSON). |
| `archsim import compose\|k8s\|terraform\|mermaid\|c4 FILE [--name NAME] [-o FILE] [--report FILE]` | A design from a docker-compose file, Kubernetes manifests, a Terraform plan, a Mermaid flowchart or a C4 diagram (`-` reads standard input) ([import](../docs/import.md)). |
| `archsim export compose\|k8s\|mermaid FILE [-o FILE]` | docker-compose, Kubernetes manifests or a Mermaid diagram of a design, auto-sized. |
| `archsim check FILE [options]` | The CI check: the design against its objectives and, optionally, a baseline ([ci.md](../docs/ci.md)). |
| `archsim catalog` | Every component type, as JSON. |
| `archsim schema` | The design document's JSON Schema. |

Options are taken by their full names only
([ADR-0056](../docs/adr/0056-the-java-cli-takes-options-by-their-full-names.md)). An option given
empty counts as not given: `-o ""` prints instead of writing.

## Exit codes

| Code | Meaning |
| --- | --- |
| 0 | Success, or a check that passed |
| 1 | An invalid design, a run over its limits, a file that cannot be read or written, a failed check |
| 2 | A usage error; for `check`, anything that stopped the check (`cannot check: ...`); for `import`, text it refuses |

A design's issues go to standard output and the refusal to standard error, except for `check`,
which writes both to standard error. A command that reads a design at an older schema first prints
on standard error a `note:` line for each value its upgrade changed
([schema.md](../docs/schema.md#versioning-and-migrations)).

## `archsim run`

`--seed` replaces the design's seed before its scenario applies, so a scenario with its own seed
keeps it. `--max-requests` and `--max-wall-seconds` set the run's limits (defaults: two million
requests, five minutes). The request limit also sets the run's event budget, 100 events per
request and at least a million; a run may have 200,000 calls in flight
([ADR-0120](../docs/adr/0120-end-a-run-at-a-budget-of-events-and-calls-in-flight.md)).

## `archsim calibrate`

What was set, the notes and the replay go to standard error; the calibrated design goes to
standard output or `-o`. Anything that stops a calibration is one line, `Cannot calibrate: ...`,
exit 1. Problems are reported in a fixed order: the mapping, the recording, the range, then the
design.

`--url` calls any server you name, private and loopback addresses included, with a 30-second
deadline, a 50 MiB cap on a response and no redirects
([ADR-0057](../docs/adr/0057-move-the-prometheus-client-into-the-engine.md)). The API's server-side
calls have a stricter policy. `--record` saves every response for `--recorded` to replay.

## `archsim check`

```bash
archsim check design.json --baseline-ref origin/main --fail-on regression
```

| Option | What it does |
| --- | --- |
| `--scenario ID` | Checks a scenario instead of the design as drawn |
| `--baseline FILE`, `--baseline-ref REF` | Compares with a baseline design, from a file or from the same file at a git ref |
| `--fail-on objectives\|regression` | What fails the check (repeatable; default `objectives`) |
| `--max-p95-increase X`, `--max-success-drop X`, `--max-cost-increase X`, `--max-knee-drop X` | Regression thresholds |
| `--knee` | Also compares breaking points (slower) |
| `--format markdown\|json`, `-o FILE`, `--json-out FILE` | The output: a pull-request comment or JSON |
| `--report-url URL` | A link to the full report, in the comment |

Exit 1 always means the check failed. `--baseline-ref` runs the `git` on the `PATH`, each command
with a 60-second deadline. A design the ref does not have is checked against its objectives alone.
A baseline that cannot be simulated is a note in the result, not a failure.

## Tests

```bash
./gradlew :archsim-cli:test
```

Each command's recorded cases are in `src/test/resources/io/archsim/cli/<command>-cases.json.gz`:
the arguments, the files read, the exit code, the output and the files written. `Replays` turns
each into a test: the same exit code and the same text, word for word, or the same JSON values.
The recordings come from the Python CLI before the Java port and are not recorded again; when an
intended change breaks one, see
[When a parity test fails](../docs/development.md#when-a-parity-test-fails). The other tests
cover what the recordings cannot, such as git baselines, file encodings and the number options.
