---
status: proposed
date: 2026-11-29
decision-makers: Majid Abarghooei (owner)
---

# 0124. Hold CI's change rules to the files the tests read

## Context and Problem Statement

CI runs only the jobs a change can affect: archsim-tools' `ChangedParts` matches each changed
file against `Rules`, and the jobs no file needs skip ([docs/ci.md](../ci.md#which-jobs-a-change-runs)).
The rules were kept by hand, from what people remembered the tests read. The web app's tests read
files in the repository outside the web app (the privacy page's facts in archsim-app's sources,
`deploy/backup.sh` and `deploy/compose.yaml`, the API's and the hosted proxy's request body limits
in `ArchsimProperties.java` and `deploy/Caddyfile`, the benchmark workflow, the README, the code of
conduct), and no rule sent a change to them to the Web job: a change to the sandbox lifetime or
the backup count merged green and turned the next web pull request red. Two files archsim-engine's
tests read, `apps/web/src/data/landing-run.json` and the breaking-point cases, did not run the
Java job either.

How do the rules stay right as tests start reading other files?

## Decision Drivers

- A change to a file a test reads runs that test's job.
- CI still runs no more than a change needs.
- A test that starts reading another file cannot do so unnoticed.

## Considered Options

- The tests list what they read, guards keep the web tests' list complete, and the rules' tests
  hold `Rules` to the lists
- Run the Web job on every change
- Keep the rules by hand, and fix them as they are found wanting

## Decision Outcome

Chosen option: "the tests list what they read", because it keeps CI's short runs and turns a missed
rule into a failing test instead of a red pull request later.

- **The web tests' list.** `apps/web/src/test/repository-reads.txt` names the files in the
  repository outside the web app that its tests read, list or check, a folder ending in `/`. It was
  measured: the web tests ran with `node:fs`'s reading, listing and checking functions recording
  every such path.
- **Guards keep it complete.** `src/test/repository-reads.ts`, a setup file every test file loads,
  wraps those functions (`syncBuiltinESMExports`, so imports by name see them; a function's own
  properties kept) and fails a test whose call touches such a file the list does not name, naming
  the file. Vite loads a test's modules itself, out of that wrapper's sight, so a plugin in
  `vitest.config.mts` refuses a module from such a file. Both decide with `repository-files.mjs`.
- **The Java tests' lists.** Each module's build file names what its tests read in
  `readsFromTheRepository(...)` (ADR-0123).
- **The rules' tests.** `RulesTests` reads both: every file the web tests' list names, or that is
  in a folder it names, must run the Web job; every file the build file of a module that
  `settings.gradle.kts` includes names, or that is in such a folder, must run the Java job. A call
  given anything but string literals fails, since the test could not see what it names. The rules
  gained what those tests found missing: the web tests' twelve files run Web, the engine's two run
  Java, and the list itself runs both.

Only the Java and Web jobs are held this way. The rules for End-to-end, the website's build and
`ArchSim check` are still kept by hand: the catalog the website's home page imports gained the
website's job here because it was found, not because a test found it.

### Consequences

- Good, because a change to a file the Java or web tests read runs their job, and a new read that
  is not listed fails a test before it merges.
- Good, because CI still runs no more than a change needs: Web runs for the files its tests read,
  not for every change.
- Neutral, because every web test file pays for the wrapped functions: a check of the path on each
  call, too little to see in the suite's time.
- Bad, because the guards cannot see every read: a refusal the code under test catches and goes
  on, a native module's own reads (Tailwind's scanner) and a process a test starts. Reading the
  tests is still the check for those.
- Bad, because `RulesTests` reads `settings.gradle.kts` and the build files with a pattern, not with
  Gradle: it takes the string literals given to `include(...)` and `readsFromTheRepository(...)`
  calls, and fails on anything else in them.

### Confirmation

`repository-reads.test.ts` holds the guard to it: a listed file or folder may be touched, the web
app's own files and files outside the repository may be touched, an unlisted file is refused,
naming it and the list, whichever way it is touched (a file URL, a Buffer, `node:fs/promises`, a
listing, a check, a copy, `realpath`, `openAsBlob`, a glob), and the list names only paths the
repository has. `repository-modules.test.ts`, in the node environment, holds the plugin to it: an
unlisted file's module is refused, a listed one loads; without the plugin it fails. `RulesTests`
failed for the fourteen files above before the rules changed, and passes with them.

## Pros and Cons of the Options

### Run the Web job on every change

- Good, because no rule could miss a file the web tests read, and the job takes about two and a
  half minutes.
- Bad, because a docs or Java change would run it for nothing, and it would not help the Java job,
  whose rules missed two files too.

### Keep the rules by hand, and fix them as they are found wanting

- Good, because nothing changes.
- Bad, because each missing rule is found by a red pull request that did not cause it.

## More Information

- [ADR-0123](0123-make-the-repository-files-that-tests-read-their-inputs.md), the Java tests'
  lists.
- [ADR-0078](0078-build-the-website-as-a-static-export-of-the-web-app.md), the website's job.
- [docs/ci.md](../ci.md#which-jobs-a-change-runs), which jobs a change runs.
