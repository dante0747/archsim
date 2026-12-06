# Contributing to ArchSim

Thanks for helping. In ArchSim, a correct model and honest assumptions matter more than features.
Read [architecture](docs/architecture.md) and the [simulation model](docs/simulation-model.md)
before changing behaviour, and [developing ArchSim](docs/development.md) for the repository's
layout and its tests.

By taking part you agree to the [Code of Conduct](CODE_OF_CONDUCT.md). Report security issues as
[SECURITY.md](SECURITY.md) describes, never in a public issue.

## Development setup

You need a JDK 25, Node.js 20.9 or later (24 recommended) with npm, and PostgreSQL 16 (Docker
Compose starts one). Run the stack from source as
[getting started](docs/getting-started.md#run-from-source) describes; the `Makefile` wraps the same
commands (`make dev-db`, `make api`, `make worker`, `make web`). Then turn on the commit message
check:

```bash
make hooks        # or: git config core.hooksPath .githooks
```

The hook runs with `$JAVA_HOME`'s Java, else `java`, and needs Java 22 or later.

## Checks

Run what CI runs before opening a pull request:

```bash
# Commit messages on the branch
java archsim-tools/src/main/java/io/archsim/tools/commits/CheckCommits.java --range main..HEAD

# Java: formatting, Checkstyle, Error Prone and NullAway, tests, coverage
./gradlew format
./gradlew build

# Black-box API tests (needs PostgreSQL: docker compose up -d postgres)
./gradlew :archsim-api-tests:apiTest -Parchsim.api.start=java

# Web
cd apps/web
npm run lint && npm run typecheck && npm test && npm run build
npx playwright install chromium   # once
npm run e2e                       # the main path in Chromium, against the build above
```

`./gradlew build` fails on any Checkstyle finding; fix the code, never the rules
([Java conventions](docs/java-conventions.md)). Which tests to write, and how to run one:
[development](docs/development.md#tests).

`npm run e2e` starts its own API and worker on port 8002 (on a throwaway database) and the web app
on 3002, so a stack on 3000/8000 is left alone. It needs the API's jar
(`./gradlew :archsim-app:bootJar`) and a fresh `npm run build`. On a failure,
`npx playwright show-trace apps/web/test-results/<test>/trace.zip` replays it.

## Pull requests

- One change per pull request. Explain *why*, not only *what*.
- Add or update tests for behaviour changes. Simulation changes need tests that check behaviour
  (direction and accounting), not just that the code runs.
- Update the docs your change makes wrong, following [Documentation](#documentation).
- A significant decision (hard to reverse, a contract others rely on, or how accuracy is judged)
  adds an [architecture decision record](docs/adr/README.md) in the same pull request.
- Commit messages are [Conventional Commits](https://www.conventionalcommits.org):
  `type(scope): description`, imperative, lower case, at most 100 characters
  (`feat(engine): add a circuit breaker component`). Types: `feat`, `fix`, `docs`, `style`,
  `refactor`, `perf`, `test`, `build`, `ci`, `chore`, `revert`; `!` after the type or scope marks a
  breaking change. No AI co-author trailer. One logical change per commit, and each commit builds.
- New dependencies need a reason in the description. No telemetry, no paid services.
- Never commit secrets, `.env` files, local databases or generated reports.

## Documentation

Docs are short and say each thing once:

| What | Where it lives |
| --- | --- |
| What changed in a release | [CHANGELOG.md](CHANGELOG.md): one to three lines per entry |
| Why it was built this way | an [ADR](docs/adr/README.md) |
| How to use a feature | the page in `docs/` that covers it |
| How a module works | its `README.md`: purpose, how to run and test it, where to start reading |
| Limits and gaps | [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md) |
| What a class does | its Javadoc |

Write for someone using or changing the code today: no history ("ported", "used to", "stage 4")
unless it still explains the code, and no version numbers or counts a tool does not keep up to
date. Link to the one place a fact lives instead of repeating it. Everything under `docs/` is
published on [archsim.io](https://archsim.io/docs/), and CI fails on a broken link.

## Changing simulation semantics

People compare runs and rely on reproducing them, so engine changes are held to a higher bar:

1. A change that can alter results for the same document and seed (event order, random streams,
   distributions, metric definitions, analysis thresholds) **bumps the engine's version**,
   `EngineVersions.ENGINE`. Every report records it, and comparisons warn when two runs used
   different versions. ArchSim's own version, `version` in `gradle.properties`, is a different
   number that moves with each release
   ([ADR-0076](docs/adr/0076-version-archsim-apart-from-its-engine.md)).
2. The parity tests will fail. Record the change as a departure and explain it in the pull request:
   [When a parity test fails](docs/development.md#when-a-parity-test-fails). The analytic checks
   (`QueueingTheoryTests`, `StarterReferenceTests`, `EstimateAgreementTests`) must keep passing.
3. Keep request accounting exact: every request ends in exactly one outcome, and each part keeps
   the [accounting invariants](docs/simulation-model.md#accounting-invariants).
4. Update [docs/simulation-model.md](docs/simulation-model.md) so it matches the code.

A **schema change** bumps `ArchitectureDocument.SCHEMA_VERSION`, adds a step at the end of
`Upgrades.CHAIN` ([ADR-0023](docs/adr/0023-upgrade-chain-on-the-json.md)), and adds a test that an
old document still loads.

A **database change** is a new Flyway migration in `archsim-app/src/main/resources/db/migration/`
([archsim-app](archsim-app/README.md#the-database)).

A change to **component metadata** (fields, ports, defaults) needs
`./gradlew :archsim-engine:generate` to rewrite the web app's fixtures.

## Adding a component type

A new technology is added in the model and the engine only; the API and the web UI pick it up from
the catalog. [Adding a component type](docs/extending-components.md) walks through it.

## Working with AI assistants

You may use AI coding assistants. The repository gives them its rules:

- [AGENTS.md](AGENTS.md), for any assistant: the standards, the checks to run before saying a
  change is done, and the rules never bent.
- [CLAUDE.md](CLAUDE.md) and `.claude/`, which Claude Code loads: the skills `java-conventions`,
  `test-first` and `conventional-commits`; the `java-reviewer` agent, which reviews a Java change
  before it is committed; and the `site-critic` agent, which reviews archsim.io and the hosted demo
  before a release.

What an assistant writes gets the same checks and review as anyone's, and:

- **You are the author.** Read, understand and test every line before you submit it.
- **Say so in the pull request.** Name the assistant and what it did; the template asks. Commit
  messages carry no AI co-author trailer, and CI refuses one: the Contributor License Agreement is
  signed by a person, who is the author.
- **Submit only what you may.** Section 6 of the agreement asks you to confirm the output does not
  reproduce someone else's work under terms you could not submit.
- **A person answers for every issue, pull request and review reply.** An agent may not open or
  update them unattended; a pull request no person answers for is closed.

## Bugs

Report bugs with the bug report form, which adds the `bug` label. Keep that label for things that
do not work as documented: crashes, wrong results, broken accounting, runs that do not reproduce
from the same seed. Ideas go in a feature request.

## Licensing of contributions

ArchSim is licensed under the [AGPL-3.0](LICENSE) (`AGPL-3.0-only`) and also offered under a
commercial license ([ADR-0067](docs/adr/0067-license-under-agpl-3.0-with-a-commercial-license.md)).
That needs the right to license every contribution both ways, so a pull request from outside the
project is merged only once its author has signed the
[Contributor License Agreement](CLA.md). You keep the copyright in your contribution
([ADR-0075](docs/adr/0075-ask-outside-contributors-to-sign-a-contributor-license-agreement.md)).

The agreement is a draft under legal review; until it is in force, outside pull requests wait.
Then a bot asks each new contributor to sign on their pull request, and one signature covers every
later contribution.

## Questions

Open a [discussion](https://github.com/dante0747/archsim/discussions) or an issue with the question
form.
