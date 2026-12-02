---
status: proposed
date: 2026-11-29
decision-makers: Majid Abarghooei (owner)
---

# 0123. Make the repository files that tests read their inputs

## Context and Problem Statement

Gradle's build cache is on (`gradle.properties`): a task whose inputs it has seen takes its result
from the cache instead of running. The tests of several modules read the repository's shared
files (the examples, the frozen Python engine's golden files, the compose files, the benchmark
results) under the root the build passes them as the system property `archsim.repoRoot`. Gradle
cannot see those reads. archsim-model declared none of them, archsim-engine and archsim-app a few,
and the absolute root itself was an input. So a pull request that changed only a template, a
golden file or the hosted kit's `deploy/compose.yaml` got the tests that read it `FROM-CACHE` in
CI, passing on the result of the files as they were. And the absolute path kept two checkouts of
the same files (a worktree, CI's runner) from sharing a cache entry.

How should the build pass tests the repository's root, so that a change to a file they read runs
them again, and the same files elsewhere hit the same cache entry?

## Decision Drivers

- A change to a file a test reads runs that test again.
- The cache answers for the same files in another checkout.
- One way to pass the root, the same in every module.
- A change that touches no file a test reads still takes its result from the cache.

## Considered Options

- A `build-logic` helper: the root relative to the tests' working directory, and the folders and
  files each module's tests read as the task's inputs, by their path from the root
- The same helper with a `CommandLineArgumentProvider` class that holds the root, not as an input,
  and the files as inputs
- Make the whole repository an input of every test task
- Never take a test result from the cache
- Copy the shared files into each module's test resources

## Decision Outcome

Chosen option: "a `build-logic` helper", because it reruns exactly the tests whose files changed,
keeps cache entries the same across checkouts and across changes to the build's own code, and
puts the list of what a module's tests read in its build file, beside its other test settings.

`build-logic`'s `Test.readsFromTheRepository(vararg paths)` gives a test task the system property
`archsim.repoRoot` relative to its working directory, its module's folder, so `..`: the same value
in every checkout. A test that hands the root to another process makes it absolute first, as the
tests that start `sh`, `bash` and `node` already did. It declares the named paths as the task's
inputs with relative path sensitivity: one file tree from the root that includes only them, so
each file is keyed by its path from the root, and a file moved from one named folder to another
changes the key. It fails the build when the repository has no such path, so a typo or a renamed
file cannot quietly leave its tests answered from the cache. Every test task that reads the
repository uses it, and none sets `archsim.repoRoot` itself:

- archsim-model: the golden files, the examples and the web app's starter.
- archsim-engine: those, `gradle.properties`, one Kafka run's measurements, and the files the
  generate task writes, which it already named.
- archsim-app: the examples, the calibration fixtures, the Python API's last schema, both compose
  files of the repository's root and the hosted kit's, the end-to-end launcher and its own build
  file.
- archsim-benchmarks: the results and validation pages it already named, as before.
- archsim-tools: the hook, the CI and release workflows, the check action, `gradle.properties`,
  both compose files and the AWS snapshot archsim-model ships.
- archsim-api-tests' unit tests, and the measured runs and black-box suite whose results are never
  reused, take the root and name no files.

The lists were measured, then completed by reading the tests. Each module's tests ran once with a
Java Flight Recorder recording of every file the test JVM read (`jdk.FileRead`, no threshold), and
every read under the root outside the module's own sources and build output is named. A recording
sees only the test JVM's own reads on the system it ran on, so three entries come from reading the
tests instead: the commit hook, which `sh` runs; k6's script, which `node` runs; and the check
action, whose tests run only on Linux. archsim-cli's and archsim-mcp's tests read no file under the
root: they work from their own test resources and folders they create. `docs/java-conventions.md`
describes the recording, so the lists can be measured again.

### Consequences

- Good, because a change to a template, a golden file or a compose file runs the tests that read
  it, in CI and locally.
- Good, because another checkout of the same files takes the same results from the cache.
- Neutral, because a test task's inputs now include the files it reads, so Gradle fingerprints
  them: the golden files and the benchmark results are the largest, and they were read anyway.
- Bad, because the lists must be kept: a test that starts reading another file through the root,
  and is not named, takes its result from the cache when that file alone changes.
  `docs/java-conventions.md` and the `java-conventions` skill say so, and how to check.
- Bad, because a test that only checks that a path exists (archsim-tools' rules test checks every
  path a rule names, the black-box suite's configuration checks for `examples/`) still depends on
  the whole tree, which no list can name.
- Bad, because `archsim.repoRoot` is relative now: a test that hands it to another process
  running elsewhere must make it absolute first. `docs/java-conventions.md` says so.

### Confirmation

Manual checks, run for this change, the first of which `docs/java-conventions.md` describes:

- A file a test reads: archsim-model's and archsim-app's tests run, then `UP-TO-DATE`; with
  `deploy/compose.yaml` changed only archsim-app's run; with an example changed both run; with the
  changes undone both are `FROM-CACHE`.
- A file moved between named folders: with `parity/golden/manifest.json` moved into `examples/`,
  archsim-model's tests run, and fail.
- A name the repository does not have: with the web app's starter moved, configuring
  archsim-model's tests fails, naming the path.
- Another checkout: a copy of the tracked files at another path takes the model's, the app's, the
  engine's, the tools' and the benchmarks' test results `FROM-CACHE`.
- A change to the build's own code: with a comment changed in `build-logic`, the copy's test tasks
  stay `UP-TO-DATE`; only the build's compilation runs.

## Pros and Cons of the Options

### The same helper with a `CommandLineArgumentProvider` class

The class would give the JVM `-Darchsim.repoRoot=<absolute root>`, with the root `@Internal` and
the files `@InputFiles`.

- Good, because the root stays absolute, as tests saw it before.
- Bad, because Gradle keys a class it fingerprints as an input by the classpath that loaded it:
  every change to `build-logic`, or a new version of a plugin on its classpath, would run every test
  that names files again, as a first version of this change did.

### Make the whole repository an input of every test task

- Good, because no test could read a file the build does not see.
- Bad, because any change anywhere, a doc or the web app, would run every module's tests, and
  Gradle would fingerprint the whole tree, `node_modules` included, for every test task.

### Never take a test result from the cache

- Good, because no stale result could pass.
- Bad, because every build would run every module's tests, minutes each, the cost the cache is
  there to save, and up-to-date checks would still miss a changed file the task does not declare.

### Copy the shared files into each module's test resources

- Good, because the test classpath would carry them, and Gradle tracks the classpath.
- Bad, because every module would need a copy task per folder, and the examples and golden files
  belong where the web app, the API and the docs also read them.

## More Information

- [ADR-0021](0021-java-build-conventions.md), the Java build's conventions, which turned the build
  cache on.
- [ADR-0052](0052-record-the-frozen-engines-simulation-baselines-once.md), the simulation
  baselines the engine's measured parity run reads.
- [docs/java-conventions.md](../java-conventions.md#tests), the rule for tests and how to record
  what they read.
