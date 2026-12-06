# Getting started

Run ArchSim on your own machine, or try it first at [app.archsim.io](https://app.archsim.io/)
with nothing to install. Three ways in, from the quickest:

1. [Run everything in Docker](#run-everything-in-docker): the web app, the API and a simulation
   worker, without installing Node.js or PostgreSQL.
2. [Run from source](#run-from-source): the same stack, each part in a terminal of its own, for
   working on ArchSim.
3. [The command line](#the-command-line) and [the MCP server](#the-mcp-server): the engine alone,
   no web stack or database.

Then take [the five-minute tour](#a-five-minute-tour).

## What you need

| To... | You need |
| --- | --- |
| Run everything in Docker | Docker with Compose. To run images built from your checkout, also a JDK 17 or later to start Gradle (it downloads JDK 25 for the build when none is installed) |
| Run from source | A JDK 25, Node.js 20.9 or later (24 recommended) with npm, and PostgreSQL 16, which Docker Compose can start for you |
| Use the CLI or the MCP server | A JDK 25 |
| Work on ArchSim | What [CONTRIBUTING.md](../CONTRIBUTING.md#development-setup) lists |

Commands are for a POSIX shell (Linux, macOS, Git Bash). `./gradlew` also runs in Windows
PowerShell; other differences are noted where they matter.

## Run everything in Docker

```bash
git clone https://github.com/dante0747/archsim.git
cd archsim
docker compose up        # PostgreSQL, migrations, the API, a worker and the web app
```

Open <http://localhost:3000>, choose **Open the starter example**, and press **Simulate**
(Ctrl/⌘ Enter).

- Compose pulls the release's images at the version the checkout names (`version` in
  `gradle.properties`): `ghcr.io/dante0747/archsim-app` (the API, the worker and the migration)
  and `ghcr.io/dante0747/archsim-web`, both for amd64 and arm64.
- A one-shot `migrate` service brings the database to the latest schema, then the `api` starts,
  and a `worker` simulates the runs the API queues.
- Ports are bound to `127.0.0.1` because the stack runs without sign-in. Read
  [deployment.md](deployment.md) before letting anyone else in.
- More workers: `docker compose up --scale worker=3`.

### Your own build

The release's images don't hold your changes. To run the stack on images built from your
checkout, build the API's image, `archsim-app:local`, with Jib, and add
`docker-compose.local.yml`, which runs it and builds the web image from `apps/web/Dockerfile`:

```bash
./gradlew :archsim-app:jibDockerBuild    # make image; again after changing the Java code
docker compose -f docker-compose.yml -f docker-compose.local.yml up --build
```

`make up-local` does both.

## Run from source

Start PostgreSQL and build the API's jar:

```bash
docker compose up -d postgres
./gradlew :archsim-app:bootJar
```

Start the API (it migrates the database when it starts) and a simulation worker, each in a
terminal of its own. The worker takes three runs at once, with the heap
[archsim-app's README](../archsim-app/README.md#the-workers-heap) asks for:

```bash
java -jar archsim-app/build/libs/archsim-app.jar api
```

```bash
ARCHSIM_MAX_CONCURRENT_RUNS=3 java -Xmx2g -XX:+ExitOnOutOfMemoryError -jar archsim-app/build/libs/archsim-app.jar worker
```

In a third terminal, start the web app:

```bash
cd apps/web
npm ci
npm run dev
```

Open <http://localhost:3000>, choose **Open the starter example**, and press **Simulate**. Once
the API is running, `java -jar archsim-app/build/libs/archsim-app.jar seed` creates one project
per example file.

The parts find each other by their defaults: the API and the worker use compose's PostgreSQL at
`postgresql://archsim:archsim@127.0.0.1:5432/archsim`, and the web server calls the API at
`http://127.0.0.1:8000` (`ARCHSIM_API_URL`). For another database, set `ARCHSIM_DATABASE_URL`
for the API and the worker alike. Every setting is in [.env.example](../.env.example).

- **Windows PowerShell:** set variables with `$env:ARCHSIM_DATABASE_URL = "postgresql://..."`,
  and `$env:ARCHSIM_MAX_CONCURRENT_RUNS = "3"` before the worker's `java` command.
- **`make`:** on a POSIX shell, the [Makefile](../Makefile) wraps these commands (`make dev-db`,
  `make api`, `make worker`, `make web`, `make seed`).

## A five-minute tour

1. On the home page, open **Black Friday on Kubernetes**: Shoppers → a Kong gateway → a Go
   checkout service on Kubernetes (HPA 3→14 pods) → a Redis catalog cache, PostgreSQL with two
   read replicas, and a payments API, with traffic ramping from 300 to 1,500 req/s over two
   minutes. Before anything runs, the **design review** (bottom left) finds three low risks: the
   gateway sets no timeout on the checkout service, the checkout's 224 blocking workers can wait
   on a database that accepts 180 connections, and the gateway is a single instance.
2. Press **2** for **Test**, then **Simulate** (Ctrl/⌘ Enter). The run replays automatically:
   from about 30 s the checkout service goes red as the ramp outruns its three pods, its queue
   fills and it turns requests away while new pods start, and it recovers at about 80 s with
   seven pods. Scrub the timeline to see any second on the canvas. The **Test plan** panel says
   whether the objectives (p95 ≤ 500 ms, availability ≥ 99.5%) held. Here they didn't: p95
   561 ms, 98.8% of requests served, and the worst moment at 46 s, when 80% were.
3. In the Test plan, **Add failure** offers quick tests such as **Lose Catalog cache for 15 s**
   (58–73 s). Pick it and simulate again. The checkout reads the catalog from PostgreSQL instead,
   which takes the extra reads easily, but each read takes longer and the checkout, still short
   of pods, turns more requests away: "success fell to 96% during Outage · Catalog cache" (97% in
   the same seconds without the failure). Over the whole run p95 rises from 561 to 620 ms and
   availability falls from 98.8% to 98.4%. The failure's block on the timeline shows when and
   where it hurt; the run recovers about 9 s after the cache comes back.
4. Press **3** for **Results**. **Answer** gives the verdict ("No, it doesn't hold up."), the
   objectives and a monthly cost estimate ($844). **Compare → Simulate all scenarios** puts every
   scenario on the **Cost vs. speed** map: 3 fixed pods are $16 a month cheaper but fail 36% of
   the requests, the autoscaler misses both objectives while its pods start, and 14 fixed pods
   meet both (p95 370 ms, all but one request served) at $590 a month more.
5. **Breaking point** sweeps the load and finds the highest load that still meets the objectives.
   **Report** gives you a Markdown write-up; **Ctrl/⌘ K → Export** gives docker-compose,
   Kubernetes or Mermaid scaffolding.

The numbers are the shipped template's with its seed, 42; another engine version may move them
a little. The template's inputs are illustrative assumptions. Every workspace is described in
[features.md](features.md).

## Two version numbers

ArchSim's version names the release; the engine has a version of its own, which changes only
when the same design and seed could give different results. A release that changes a page, the
API or a template leaves it alone. `archsim --version` prints both, and every report records the
engine's. A run simulated again on the same engine gives the same result digest, and comparisons
warn when two runs had different engines
([ADR-0076](adr/0076-version-archsim-apart-from-its-engine.md)).

## The command line

The engine works without the web stack, with the same answers as the web app. Gradle installs
the `archsim` command into `archsim-cli/build/install/archsim/bin/` (`archsim.bat` on Windows);
put that folder on your `PATH`. It runs on the Java 25 that `JAVA_HOME` names, else the one on
the `PATH`.

```bash
./gradlew :archsim-cli:installDist
export PATH="$PWD/archsim-cli/build/install/archsim/bin:$PATH"
archsim validate examples/cache-aside-starter.json
archsim analyze examples/cache-aside-starter.json   # sizes, cost, design review; no simulation
archsim run examples/cache-aside-starter.json --scenario one-api-replica --out report.json
archsim compare examples/cache-aside-starter.json --a baseline --b three-api-replicas
archsim export k8s examples/cache-aside-starter.json -o manifests.yaml
```

[Importing](import.md), [calibrating](calibration.md) and [checking designs in CI](ci.md) have
pages of their own. Every command, flag and exit code is in
[archsim-cli's README](../archsim-cli/README.md).

## The MCP server

`archsim-mcp` gives AI coding agents (Claude Code, Claude Desktop, Cursor and others) the engine
as tools over stdio, with no browser, API server or network:

```bash
./gradlew :archsim-mcp:installDist
claude mcp add archsim -- "$PWD/archsim-mcp/build/install/archsim-mcp/bin/archsim-mcp"
```

[AI agents](agents.md) covers other clients, the tools, and the WebMCP tools the web app offers
to an agent in your browser.

## Next steps

- [Features](features.md): every workspace, technology behaviour and integration.
- [Simulation model](simulation-model.md): what is and isn't modeled, and how.
- [How accurate is ArchSim?](validation.md): predictions checked against real stacks.
- [Troubleshooting](troubleshooting.md) if something doesn't start.
- [All documentation](README.md).
