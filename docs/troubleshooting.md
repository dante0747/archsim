# Troubleshooting

If your problem isn't listed, open an issue with the bug report form.

## The stack

**`docker compose up` cannot pull `ghcr.io/dante0747/archsim-app` or `archsim-web`.** Compose
pulls the release images at the version the checkout names. Check that Docker reaches `ghcr.io`
(a proxy or a firewall may block it). A commit that has just changed the version names images
its release has not published yet: check out the latest release's tag (`git checkout v<version>`),
or run [your own build](getting-started.md#your-own-build).

**Compose runs the release, not your change.** `docker-compose.yml` runs the release's images.
Add `docker-compose.local.yml` to run [your own build](getting-started.md#your-own-build).

**With `docker-compose.local.yml`, compose cannot find the image `archsim-app:local`.** Compose
never pulls or builds it: build it with `./gradlew :archsim-app:jibDockerBuild` (`make image`),
and again after changing the Java code.

**Back on the release's images, the worker keeps restarting: "the database is at V…, this worker
needs V…".** Your own build (`docker-compose.local.yml`, or the API run from source) migrated the
database past the release, and both stacks share it (`archsim_pgdata`). The release's `migrate`
leaves a newer schema alone, and its worker refuses it. Go back to your own build
(`make up-local`), or wait for the release that carries the migration. `docker compose down -v`
starts afresh, but deletes the database and everything in it.

**The web app says it cannot reach the API.** Start the API as
[Run from source](getting-started.md#run-from-source) shows. If it runs elsewhere, set
`ARCHSIM_API_URL` for the web server (default `http://127.0.0.1:8000`).

**Runs stay queued.** No worker is running. Start one (`make worker`, or archsim-app's jar in the
`worker` role) with the API's `ARCHSIM_DATABASE_URL`. With Compose, check that the `worker`
service is up.

**A worker stops with `OutOfMemoryError`.** Its runs share its heap, and a worker that runs out
stops on purpose (`-XX:+ExitOnOutOfMemoryError`); its runs are requeued. Give it the heap
[archsim-app's README](../archsim-app/README.md#the-workers-heap) asks for, or lower
`ARCHSIM_MAX_CONCURRENT_RUNS`.

## Windows

**Connections to `localhost` stall.** With Docker Desktop on Windows, `localhost` may try IPv6
first and stall. Use `127.0.0.1`, as the defaults do.

**The CLI shows `→` garbled.** The `archsim` command writes UTF-8 whatever the console's
encoding. On a console with a legacy code page, switch it to UTF-8 first: `chcp 65001`.

## Privacy

**Next.js telemetry.** Neither the API nor the web app phones home, and the npm scripts and the
Docker image switch off Next.js's anonymous telemetry (`NEXT_TELEMETRY_DISABLED=1`) unless you
set it yourself ([SECURITY.md](../SECURITY.md)).
