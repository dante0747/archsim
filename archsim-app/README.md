# archsim-app

The HTTP API and the run workers: one Spring Boot jar, started in one of four roles
([ADR-0014](../docs/adr/0014-one-deployable-application-with-roles.md)). Every endpoint is in
[api.md](../docs/api.md), every setting in [.env.example](../.env.example), and how a run
moves from the API to a worker in [architecture](../docs/architecture.md#run-lifecycle).

## Running it

```bash
./gradlew :archsim-app:bootJar
java -jar archsim-app/build/libs/archsim-app.jar api       # http://127.0.0.1:8000
java -jar archsim-app/build/libs/archsim-app.jar migrate
java -jar archsim-app/build/libs/archsim-app.jar seed
ARCHSIM_MAX_CONCURRENT_RUNS=3 java -Xmx2g -XX:+ExitOnOutOfMemoryError \
  -jar archsim-app/build/libs/archsim-app.jar worker
```

| Role | What it does |
| --- | --- |
| `api` | Serves `/api/v1`. Migrates the database first, unless `ARCHSIM_AUTO_MIGRATE=false`. |
| `migrate` | Brings the database to the latest schema, then exits. |
| `worker` | Simulates the runs the API queues, until stopped. No web layer. |
| `seed` | Makes one project per example in the default workspace, skipping names that exist, then exits. |

The worker and the seed never migrate. On a database at another schema version they stop and say to
start the API first.

The API listens on `127.0.0.1` only. To let other machines in, set `--server.address=0.0.0.0` (or
`SERVER_ADDRESS`), add the name they use to `ARCHSIM_ALLOWED_HOSTS`, and read
[SECURITY.md](../SECURITY.md) first. Other Spring Boot options go on the command line the same way
(`--server.port=8001`). The OpenAPI document is at `/api/v1/openapi.json`, the interactive docs at
`/api/v1/docs`.

### The image

Jib builds one image for every role, without a Dockerfile. `./gradlew :archsim-app:jibDockerBuild`
(`make image`) builds `archsim-app:local` for this machine, which `docker-compose.local.yml` runs. A
release publishes `ghcr.io/dante0747/archsim-app:<version>` for amd64 and arm64
([ADR-0077](../docs/adr/0077-publish-release-images-to-ghcr-and-run-them-from-compose.md)). In the
image the API listens on every interface of its container, and every role exits when it runs out
of heap.

### The worker's heap

A worker's runs share its heap
([ADR-0053](../docs/adr/0053-simulate-runs-in-the-java-apps-worker-role.md)). Give it 512 MB of
`-Xmx` per run it takes at once (`ARCHSIM_MAX_CONCURRENT_RUNS`), plus 256 MB. Three runs need
1,792 MB, so compose, `make worker` and the end-to-end tests use `-Xmx2g`. Raise the heap when you
raise the runs.

Always start a worker with `-XX:+ExitOnOutOfMemoryError`. A worker that runs out of heap stops,
compose starts it again, and its runs are requeued once their leases end. A run fails only if its
worker stops a second time.

512 MB is about twice what the heaviest run measured needed at the default `ARCHSIM_MAX_REQUESTS`
of 2 million: 246 MB, for a queue with no backlog limit and one slow consumer, which keeps nearly
every request in memory. The heap a run needs grows by about 128 MB per million requests that limit
allows.

## The database

Flyway owns the schema, in `src/main/resources/db/migration/`. A schema change is a new
`V<n>__<what>.sql`; never edit one that has shipped. SQL is written by hand with `JdbcClient`, in
repositories only ([ADR-0008](../docs/adr/0008-jdbcclient-and-flyway.md)).

`V1` is the schema the Python API's Alembic migrations had reached at their revision 0008. A
database at an older Alembic revision is refused. Bring it to 0008 from the tag `alembic-0008`
first, which needs Python 3.11+ and [uv](https://docs.astral.sh/uv/)
([ADR-0063](../docs/adr/0063-retire-alembic-older-databases-upgrade-from-a-tag.md)):

```bash
git worktree add ../archsim-alembic-0008 alembic-0008
cd ../archsim-alembic-0008
uv sync
ARCHSIM_DATABASE_URL=postgresql+psycopg://user:password@host:5432/archsim uv run archsim-api migrate
cd - && git worktree remove --force ../archsim-alembic-0008
```

Then migrate again with this version.

## Packages

One package per feature, each with its controller, service and repository, on a few shared
packages ([ADR-0011](../docs/adr/0011-organise-application-code-by-feature.md)). `ArchitectureTests`
checks that controllers never use a repository, repositories are package-private, SQL lives only in
repositories, shared packages know no feature, and no two features depend on each other.

| Package | What |
| --- | --- |
| `io.archsim.app` | `ArchsimApplication` and its `Role`s |
| `config` | `ArchsimProperties` (the `ARCHSIM_*` settings), the data source, and the shared `Simulator` |
| `migration` | Flyway, and the worker's and seed's schema check |
| `web` | what every endpoint shares: `/api/v1`, error bodies, body reading and size limits, CORS, security headers |
| `security`, `access` | Spring Security's filter chain, and who is asking (`Principal`) |
| `signin`, `tokens` | `/auth` (GitHub and Google sign-in, sandboxes) and personal API tokens |
| `workspaces` | workspaces, members, roles and invitations |
| `meta`, `catalog`, `examples` | health, versions, the component catalog, prices, the schema, the templates |
| `analysis` | `POST /validate` and `POST /analyze` |
| `projects` | `/projects`, and the `seed` role |
| `runs` | starting, listing, cancelling and comparing runs; seed groups |
| `worker` | the `worker` role: claims, leases, heartbeats, the reaper |
| `conversion` | `POST /export` and `POST /import` |
| `calibration` | `POST /calibrate`, its replays on `ReplayPool` |
| `reviews`, `audit` | comments, sign-offs and the history of changes |
| `shares` | share links |
| `limits`, `retention` | per-workspace limits, rate limits, request slots; deleting old rows |
| `store` | ids, timestamps and text as the database holds them |

## Tests

```bash
./gradlew :archsim-app:check
```

Unit tests, a `@WebMvcTest` slice per controller, and `ArchsimApplicationTests` for the whole
application. Database tests run on an embedded PostgreSQL 16, so they need no Docker
([ADR-0033](../docs/adr/0033-embedded-postgresql-for-tests.md)). `MigrationTests` compares the
schema Flyway builds with the recorded one in `parity/schema/`. The black-box HTTP tests are in
[archsim-api-tests](../archsim-api-tests/README.md).
