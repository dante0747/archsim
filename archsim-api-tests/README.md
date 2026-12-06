# Black-box API tests

These tests speak HTTP to a running ArchSim API (`archsim-app`) and its worker. Where a test must
set up or check rows directly (an expired session, a sandbox, a stored hash), it uses JDBC: the
PostgreSQL tables are part of the contract.

## Running them

PostgreSQL must be running (`docker compose up -d postgres`). Then:

```bash
./gradlew :archsim-api-tests:apiTest -Parchsim.api.start=java
```

builds the Java API's jar and starts it, on the JDK the suite runs on, once for each
[profile](#profiles) the tests use: each on its own port (8101 and up) and its own database
(`archsim_api_tests_<profile>`, dropped and created afresh). Next to each server the suite
starts a Java worker from the same jar (`archsim-app.jar worker`, with a heap and
`-XX:+ExitOnOutOfMemoryError`) with the server's settings. Each keeps five connections to its
database (`--spring.datasource.hikari.maximum-pool-size=5`), so the six profiles' servers and
workers stay well under PostgreSQL's default limit of 100 connections. Then it runs the tests
and stops them all. The logs are in `archsim-api-tests/build/api-servers/`: `<profile>.log` and
`<profile>-worker.log`.

Against servers that are already running, give their URLs instead; tests of a profile without
a URL are skipped:

```bash
./gradlew :archsim-api-tests:apiTest -Parchsim.api.url.local=http://127.0.0.1:8000 \
  -Parchsim.api.jdbc.local=jdbc:postgresql://127.0.0.1:5432/archsim
```

| Property (`-P`) | Default | Meaning |
| --- | --- | --- |
| `archsim.api.start` | | `java`: start the Java API per profile |
| `archsim.api.url.<profile>` | | base URL of a running server of that profile |
| `archsim.api.jdbc.<profile>` | | its database, for the tests that set up or check rows |
| `archsim.api.port` | `8101` | first port for started servers (profile offsets follow) |
| `archsim.api.fakeGitHubPort` | `8190` | where the stand-in GitHub listens |
| `archsim.api.postgres` | `jdbc:postgresql://127.0.0.1:5432/archsim` | where started servers' databases are created |
| `archsim.api.postgresUser`, `…Password` | `archsim` | credentials for those databases |
| `archsim.api.databasePrefix` | `archsim_api_tests` | started databases are `<prefix>_<profile>` |

`./gradlew build` compiles and checks these tests but does not run them; it runs only the
unit tests of the harness itself (`src/test`).

## Profiles

A profile is a server configuration: a set of `ARCHSIM_*` settings ([`Profile.java`](src/main/java/io/archsim/apitests/Profile.java)).

| Profile | Settings |
| --- | --- |
| `local` | no sign-in (everyone is the local owner of `default`); two extra price snapshots of a made-up provider (`ARCHSIM_PRICES_DIR`) |
| `hosted` | GitHub and Google sign-in, as a hosted server runs it; GitHub is the suite's stand-in, Google is configured but never reached; public URL `https://archsim.test`; admin email `admin@example.com`; sandboxes for visitors who do not sign in (`ARCHSIM_SANDBOXES=true`) |
| `constrained` | no sign-in; one run at a time; request bodies up to 10,000 bytes |
| `small-runs` | no sign-in; runs of at most 1,000 requests; Prometheus only at `prom.example:9090` |
| `rate-limited` | no sign-in, with a hosted server's rate limits |
| `allowlist` | no sign-in; Prometheus calls in allowlist mode (`ARCHSIM_OUTBOUND=allowlist`), only to `localhost:9090`, which must resolve to public addresses (it does not) |

A hosted server must call the suite's stand-in GitHub: `ARCHSIM_GITHUB_URL` and
`ARCHSIM_GITHUB_API_URL` are `http://127.0.0.1:<archsim.api.fakeGitHubPort>`.

## Writing a test

```java
@ApiTest(Profile.HOSTED)
class TokensTests {
    @Test
    void request_withReadToken_onlyReads(ApiServer server) {
        ApiClient ada = server.signedIn("ada");   // a new person, signed in, CSRF header set
        ...
    }

    @Test
    void change_withoutSignIn_needsNoCsrfHeaderOrToken(@On(Profile.LOCAL) ApiClient client) { ... }
}
```

- Test classes end in `Tests`; each test is named `method_state_result` (what it calls, in which
  state, what happens), like every Java test in ArchSim.
- A test method takes an `ApiServer` (clients, sign-in, the database) or a fresh `ApiClient`
  (cookies, default headers; paths are relative to `/api/v1`).
- A server is shared by every test of its profile and may outlive a run, so a test never
  assumes it is empty. People are new on every sign-in (`server.signedIn("ada")` makes a unique
  login, display name `Ada`). Without sign-in everyone is the same person in `default`, so a
  test that lists or counts what it made works in a workspace of its own
  (`Workspaces.enter(client)`).
- Every client sends its own `X-ArchSim-Client-IP` (the servers trust it from 127.0.0.1), so one
  test's limits per address never touch another's.
- `Runs` (`createProject`, `startRun`, `finishedRun`, `startLongRun`, `waitFor`),
  `Examples.starter(duration, warmup)` and `Json` are the usual steps. `server.tokenClient(...)`
  is a client with a new API token, and `server.db()` runs SQL on the server's database. A step
  that needs a status checks it with `expectStatus`, which fails the test showing the answer.

## Layout

| Path | What |
| --- | --- |
| `src/main/java` | the harness: client, servers and profiles, the stand-in GitHub, JDBC |
| `src/test/java` | unit tests of the harness (run by `./gradlew build`) |
| `src/apiTest/java` | the black-box tests (run by `apiTest`), and the steps some of them share (`Reviews`, `Shares`, `LoopbackSignIn`) |
| `fixtures/` | inputs a profile needs (a second price snapshot) |
