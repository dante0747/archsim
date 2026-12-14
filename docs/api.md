# HTTP API (v1)

Base path: `/api/v1`. JSON keys are camelCase. Keys a request body does not use are ignored, but a
design document in a body is validated against the [schema](schema.md), which refuses unknown keys.

Without sign-in (`ARCHSIM_AUTH_MODE=none`, the default) the API is local and single-user: every
request is the owner of the `default` workspace. With `ARCHSIM_AUTH_MODE=oauth` people sign in,
and projects and runs belong to the workspaces they are members of
([Sign-in, workspaces and tokens](#sign-in-workspaces-and-tokens), [SECURITY.md](../SECURITY.md)).

- OpenAPI document: `GET /api/v1/openapi.json`; interactive docs: `GET /api/v1/docs`.
- Hosted, the API is reached through the web server: `https://<host>/api/v1/...`.

## Errors

Domain errors use one shape:

```json
{
  "detail": {
    "message": "Cannot simulate: Redis Cache can miss (hit ratio 80%) but nothing reads the data on a miss: ...",
    "issues": [
      {
        "severity": "error",
        "code": "cache.miss_unrouted",
        "message": "Redis Cache can miss (hit ratio 80%) but nothing reads the data on a miss: its 'miss' port is not connected and API Servers has no link set to 'Reads only on a cache miss'.",
        "nodeId": "cache",
        "edgeId": null,
        "path": null,
        "hint": "Cache-aside: give the service a link to the database with 'Reads only on a cache miss' on. Read-through: connect the cache's 'miss' port to the database."
      }
    ]
  }
}
```

| Status | When |
| --- | --- |
| 400 | A contradictory request (both `document` and `exampleId`, say). Also a request Spring Security's request firewall refuses, answered `{"detail": "Bad Request"}`: a method other than `GET`, `HEAD`, `POST`, `PUT`, `PATCH`, `DELETE` and `OPTIONS`, or a path that is not normalized or holds an encoded `%`, `.` or backslash. |
| 401 | Sign-in is on and the endpoint needs someone, but the request has no valid session cookie or API token; or it carries a wrong API token, wherever it is sent ([API tokens](#sign-in-workspaces-and-tokens)). Sent with `WWW-Authenticate: Bearer`. |
| 403 | Your role in the workspace is too weak (a viewer editing), a change made with the session cookie lacks the right `X-ArchSim-CSRF` header, or an API token does what only a signed-in person may. Without sign-in: a request addressed to a host that is neither this machine nor one `ARCHSIM_ALLOWED_HOSTS` lists, or a change whose `Origin` is neither the page it was addressed to nor one `ARCHSIM_CORS_ORIGINS` lists. |
| 404 | An unknown project, run, example or workspace, or one in a workspace you are not a member of: the same answer, so ids reveal nothing. |
| 409 | A revision conflict on save; a report, comparison, share link or sign-off of a run that has not succeeded; a workspace's last owner leaving; a project past a workspace's project cap; a new project, design, run or share link in a workspace that stores its quota or more ([Limits](#limits)). |
| 411 | A chunked `POST`, `PUT` or `PATCH` body without `Content-Length`. |
| 413 | A body larger than `ARCHSIM_MAX_BODY_BYTES`, than 256 KB from a sandbox's guest, or than 64 KB on a route that takes no design. |
| 415 | Without sign-in, a body that is not `application/json` (or `application/*+json`): send `Content-Type: application/json` with every body. |
| 422 | An invalid document (with `issues`), a run too large, a calibration that cannot be done, or a body or query that does not fit: then `detail` is a list with one error per problem, each with its `type`, where it is (`loc`), the message (`msg`) and the value sent (`input`). |
| 429 | A rate limit ([Limits](#limits)): wait the `Retry-After` seconds. |
| 503 | No room for the request now (every request slot in [Limits](#limits) or every sandbox place is taken, or the server is stopping): wait the `Retry-After` seconds when it is given. |

## Meta

| Method | Path | Description |
| --- | --- | --- |
| GET | `/health` | `200 {"status": "ok", "database": "ok"}`, or `503 {"status": "degraded", "database": "unavailable"}` when the database cannot be reached, so health checks take the instance out of service. |
| GET | `/meta` | ArchSim's `version`, the engine, schema and report versions, the database dialect and the run limits. |
| GET | `/pricing` | `{sources}`: the price sources a design can name in `pricing`. First `generic` (illustrative rates), then every price snapshot on this server (`provider`, `region`, `date`, `file`, `sha256` of its content, and `newest` for the newest of its provider and region). A design pins one with `pricing.snapshotDate` ([pricing.md](pricing.md)). |
| GET | `/components` | The component catalog: each type's ports, settings (kind, unit, range, group, assumption flag, visibility), defaults, what is and is not modelled, presets (with `tier` and `sources`, the links behind documented numbers), and `technologyTraits`, `technologyDefaults`, `technologySources` and `technologyTiers` (core or experimental); plus `edgeFields`, `workloadFields`, `architectureFields` (the design-wide settings) and `tierNote` (the text of the "experimental" badge). |
| GET | `/schema/architecture` | The design document's JSON Schema. |
| GET | `/examples` | The bundled example designs (`id`, `name`, `description`, `tags`, `scenarioCount`). |
| GET | `/examples/{exampleId}` | One example design. |
| POST | `/validate` | `{document, scenarioId?}` returns `{valid, issues[]}`, and `upgrades[]` when upgrading the document to the current schema changed a value ([schema.md](schema.md#versioning-and-migrations)). Never saves or simulates. |
| POST | `/export` | `{document, format: "compose" \| "k8s" \| "mermaid"}` returns `{format, text, suffix, mediaType}`: scaffolding the engine writes, with empty specs filled in from its auto sizes. |
| POST | `/import` | `{format: "compose" \| "k8s" \| "terraform" \| "mermaid" \| "c4", text, name?}` (Terraform: the JSON of `terraform show -json`; Mermaid: a flowchart or a C4 diagram, or markdown holding one; C4: C4-PlantUML or Mermaid C4) returns `{document, report}`. The report lists `mapped`, `guessed`, `ignored`, `suggestions` (links to confirm) and validation `issues`. Nothing is stored. 422 when the text cannot be read as that format ([import.md](import.md)). |
| POST | `/calibrate` | Sets a design's inputs from telemetry and checks them by replaying the observed traffic ([below](#post-calibrate)). |
| POST | `/analyze` | What a run would use, computed without simulating ([below](#post-analyze)). |

### `POST /calibrate`

Body: `{document, source: "prometheus" | "otlp", mapping, prometheusUrl or recorded, range, step?,
traces?, replay?}`. `mapping` is YAML text or an object, never a path: the API reads no files.
`recorded` holds recorded Prometheus responses in place of a URL. `range` is `START/END` (times
without an offset are UTC; a recording uses its own range). `step` defaults to the mapping's;
`traces` is OTLP JSON; `replay` defaults to true.

The answer is `{document, changes, notes, calibration, summary}`; the stored project is not
changed. `summary` gives the end-to-end p95 and the largest error of all the replay's checks. It
runs in the request's workspace (`?workspace=`; editors).

The replay runs inside the request, within `ARCHSIM_CALIBRATE_MAX_WALL_SECONDS` (60 s) and
`ARCHSIM_MAX_REQUESTS`; hosted, within 20 s, and calibrations count against an hourly limit per
person. 422 when the document, mapping or telemetry cannot be used, when Prometheus fails, or when
the replay would exceed a limit. Messages name what is wrong and where, never the values sent or
what Prometheus answered. Whether the API calls the Prometheus URL at all follows
`ARCHSIM_OUTBOUND` ([.env.example](../.env.example)); sandbox workspaces never call out.
[calibration.md](calibration.md) has the mapping, the query deadline and size cap, and the
outbound policy.

### `POST /analyze`

Body: `{document, scenarioId?}`. The web app calls it as you edit; `archsim analyze` prints the
same. The answer:

- `sizing`: for each part, the `specs` it is simulated with and their `source` (`set`, `auto` or
  `scenario`), its `auto` sizes, `peakRps`, `why`, `pricePerHour`, the snapshot's `sku`, and, for a
  service, database or cache of 2 or more vCPU, `vcpus`: how its vCPUs counted (`siblingSpeed`,
  `basis`, `text`).
- `cost`: the monthly estimate by part. Each line's `priceSource` is `set` (by the user),
  `snapshot` (with `sku` and `snapshotDate`), `preset` (a technology preset's illustrative price),
  `size` or `default`; `pricing` names the source, with the snapshot's `sha256`.
- `review`, `reviewCounts`, `reviewRules`: the design review's findings.
- `peakRps`; `technologies` (each part's technology and tier); `inputs` (every performance input
  with its value and provenance: `measured`, `documented`, `assumed` or `illustrative`);
  `provenanceCounts`; `calibration`.
- `estimate`: what queueing formulas predict at the peak
  ([Instant estimate](simulation-model.md#instant-estimate-estimate)).
- `confidence`: `level` (high, medium or low), `reason`, `reasons`, `drivers`, `weightedBy` and
  `howToRaise` ([Confidence](simulation-model.md#confidence-confidence)).
- `quickCheck`: whether a quick check (`mode: "sampled"`) can answer the design:
  `{eligible, reason, requestedS, simulatedS, sampleS}`.

422 with `issues` when the document cannot be read.

## Projects

| Method | Path | Description |
| --- | --- | --- |
| GET | `/projects` | The workspace's projects, most recently updated first, with node and scenario counts. |
| POST | `/projects` | Create one in the workspace (editors) from `{document}`, `{exampleId}`, or blank; optional `name`, `description`. `201`. With `{exampleId, reuseUnedited: true}` and no `name`, answers `200` with the most recent copy of that example you made in this workspace that was never saved and still matches it, instead of making another; in a sandbox, your copy of it updated last, edits and all ([ADR-0115](adr/0115-in-a-sandbox-reopen-the-visitors-own-copy-of-a-template.md)). The web app opens templates this way. Someone else's copy is never handed back. |
| POST | `/projects/import` | Body: a raw document; older schema versions are migrated. Optional `?name=`. `201`. |
| GET | `/projects/{id}` | The project with its document and `revision`. |
| PUT | `/projects/{id}` | `{name?, description?, document?, expectedRevision?}`. Increments `revision`. `409` when `expectedRevision` is stale, or for a `document` in a workspace that stores its quota or more. |
| DELETE | `/projects/{id}` | Deletes the project and its runs. `204`. |
| POST | `/projects/{id}/duplicate` | A copy named "Name (copy)". `201`. |
| GET | `/projects/{id}/export` | The document as a download (`Content-Disposition: attachment`). |

A project created, imported or saved from a document at an older schema answers with `upgrades`,
one `{nodeId, scenarioId, setting, message}` per value the upgrade changed
([schema.md](schema.md#versioning-and-migrations)); it is left out when the upgrade changed none,
and from a project read.

Lists and new projects use the request's workspace: `?workspace=<id>` or the
`X-ArchSim-Workspace` header, else your personal workspace, else `default`. A project or run asked
for by id uses its own workspace: viewers read; editors change, create, simulate and delete;
anyone without a role there gets 404.

Saving accepts a document that is schema-valid even if graph validation fails (a dangling cache
miss port, say), so work in progress can be stored; simulating needs a fully valid one. A
schema-invalid document (unknown keys, out-of-range link settings, a wrong `schemaVersion`) is
refused with `422`. The project's name is authoritative and is copied into
`document.metadata.name`.

## Runs

| Method | Path | Description |
| --- | --- | --- |
| POST | `/projects/{id}/runs` | `{scenarioId?, label?, document?, seeds?, mode?}`. Validates, then queues: `202` with the run. `document` simulates unsaved edits and is stored with the run. `seeds` (1-10, default 1) above 1 starts a seed group: one run per seed from the document's seed up, all of one stored document, each with `groupId` and `seedIndex`; the answer is the first run. A group has at most 5 seeds when hosted, 10 with the limits off ([Limits](#limits)), and counts as that many runs against the hourly limits. `mode: "sampled"` is a quick check: answered from a steady sample when it can be (`/analyze`'s `quickCheck`; `422` with the reason when the design does not qualify), and its report carries `simulationMode`. Each run stores its seed and mode. |
| POST | `/projects/{id}/runs/batch` | `{scenarioIds: [..], document?}` (1-10 entries; `null` is the base document). Validates them all before queueing any. `202` with a list. |
| GET | `/projects/{id}/runs` | The project's runs, newest first, up to `ARCHSIM_RUN_HISTORY_LIMIT` (200), without reports. |
| GET | `/runs/{runId}` | Status, `progress` (0-1), `error`, seed, digests, and a small `summary` once finished. Poll this. |
| GET | `/runs/{runId}/report` | The full report ([shape](#report-shape)). `409` unless `succeeded`. |
| GET | `/runs/{runId}/input` | The exact document the run simulated (re-importable). |
| POST | `/runs/{runId}/cancel` | Cancels a queued run at once. A running one is stopped by the worker holding it, on any instance, at its next heartbeat (about 2 s); one still going `ARCHSIM_CANCEL_GRACE_SECONDS` (10 s) later is written `cancelled` anyway. The answer shows `cancelled`, or `running` while the cancel is on its way. |
| POST | `/runs/{runId}/rerun` | Simulates the stored input again with the same scenario, seed (a seed group's run keeps its own) and mode. `202`; the answer has `reproducesRunId`. The two runs' `resultDigest` values match when both have the same `engineVersion`. |
| GET | `/run-groups/{groupId}` | A seed group: `kind`, `baseSeed`, `size`, `mode`, `scenarioId`, `label`, `status` (`running`, then `succeeded`, `partial` or `failed`), its `runs` by seed, and `summary`, the engine's `SeedSummary` against the objectives of the document the runs used: `met`/`missed`/`undecided` of `finished`, `verdict` (`holds`, `fails`, `borderline` when the runs disagree, or null: without objectives, and while a run has no result and the finished runs agree, so always for a `partial` group that is not borderline), `confidenceCap` (`medium` when borderline), `latencyMs.p50/p95/p99`, `successRate` and `throughputRps` ranges (`{min, max, median}`), and `text` ("Meets the objectives in 4 of 5 runs · p95 98–131 ms (median 104) · seeds 42–46", with "4 of 5 runs finished" after the split while a run has no result). Viewers of the workspace; others get 404. |
| DELETE | `/runs/{runId}` | Cancels it if active, then deletes it. `204`. |

Run `status` is `queued`, `running`, `succeeded`, `failed` or `cancelled`. A failed run has
`error.message` and, for document problems, `error.issues`. The worker writes `progress` to the
database at most once a second, so every API instance reports the same value.

A project keeps its newest `ARCHSIM_RUN_HISTORY_LIMIT` runs, with some exceptions
([How long the server keeps things](deployment.md#how-long-the-server-keeps-things)). A share
link of a deleted run keeps its copy.

### Background runs and several instances

The API only queues runs. Workers (`archsim-app worker`,
[ADR-0053](adr/0053-simulate-runs-in-the-java-apps-worker-role.md)) simulate them, each on a
thread of its own, up to `ARCHSIM_MAX_CONCURRENT_RUNS` at once per worker. Any number of API
instances and workers can share one database. What a client sees:

- A run survives a worker's restart: it is queued again and simulated from the start. A run whose
  worker dies twice is `failed` with "The simulation worker stopped unexpectedly…".
- A run that exhausts a worker's heap stops that worker, and the worker's runs are requeued as
  above.
- A run still going `ARCHSIM_MAX_WALL_SECONDS` + 30 s after it started is `failed`.

The queue, leases and heartbeats are in [Run lifecycle](architecture.md#run-lifecycle); running
more workers is in [deployment.md](deployment.md#several-api-instances-and-workers).

### Report shape

```
{
  "reportVersion": "<version>",
  "window":     { "warmupS", "durationS", "measuredS", "drainS", "simulatedS" },
  "summary":    { "offeredRps", "throughputRps", "successRate", "latencyMs": {p50, p95, ...},
                  "latencyWithFailuresMs", "latencyByOp", "failureBreakdown": [...],
                  "accounting": {...}, ... },
  "timeseries": { "bucketS", "t": [...], "offeredRps", "throughputRps", "errorRps",
                  "timeoutRps", "attemptRps", "latencyP50Ms", "latencyP95Ms", "latencyP99Ms" },
  "nodes":      [ { "id", "type", "label", "status", "statusReasons", "summary", "accounting",
                    "timeseries": { "utilization", "queueMean", ... }, "config" } ],
  "edges":      [ { "id", "source", "target", "callRps", "retries", "timeouts", ... } ],
  "host"?:      { "physicalCores", "threads", "partsBusyThreads", "otherBusyThreads",
                  "busyThreads", "meanSpeed" },
  "findings":   [ { "severity", "kind", "nodeId", "title", "detail", "suggestion"?, "evidence" } ],
  "traces":     [ { "id", "op", "startS", "durationMs", "status", "attempts", "spans": [...], ... } ],
  "explain":    { "system", "latencyBreakdown" },
  "assumptions":{ "modelNotes", "technologies", "userInputs", "provenanceCounts", "calibration",
                  "components", "validationWarnings" },
  "sizing":     { "auto", "targetCpuUtilization", "nodes": { id: { "specs", "auto", "why", ... } } },
  "cost":       { "monthly", "perMillionRequests", "byNode": [...], "unpriced"?, "notes",
                  "hasCost", ... },
  "review":     [ { "severity", "rule", "title", "detail", "suggestion", "nodeIds", "edgeIds" } ],
  "estimate":   { "method", "atRps", "latencyMs": {mean, p95}, "busiest", "overloaded",
                  "saturationRps", "summary", "paths", "breakdown", "parts": [...], "notes" },
  "confidence": { "level", "reason", "reasons", "drivers": [...], "weightedBy", "howToRaise" },
  "input":      { resolved document that was simulated (auto sizes filled in) },
  "provenance": { "engineVersion", "schemaVersion", "reportVersion", "seed", "scenarioId",
                  "scenarioName", "overrides", "inputDigest", "resultDigest",
                  "requestsGenerated", "eventsProcessed", "wallSeconds", "java" },
  "simulationMode"?: { "kind", "requestedDurationS", "simulatedDurationS", ... }
}
```

`host` is there for a design with a host machine, `simulationMode` for a quick check. Metric
definitions are in [simulation-model.md](simulation-model.md#measurement-window-and-metric-definitions);
`confidence` and `estimate` in its [Confidence](simulation-model.md#confidence-confidence) and
[Instant estimate](simulation-model.md#instant-estimate-estimate) sections, `explain` and `traces`
in [Calculations behind the numbers](simulation-model.md#calculations-behind-the-numbers-explain)
and [Request traces](simulation-model.md#request-traces). `resultDigest` covers `summary`,
`timeseries`, `nodes`, `edges` and `window`, nothing else. `provenance.java` is the Java runtime
that simulated the run; `engineVersion` is the engine's own version, which changes only when the
same design and seed could give different results
([Two version numbers](getting-started.md#two-version-numbers)).

## Sign-in, workspaces and tokens

`GET /auth/config` says which mode the server runs in (`none` or `oauth`) and its sign-in
providers. In `none` mode there is nothing to sign in to and no header to send.

**Signing in (browser).** `GET /auth/{github|google}/login?next=/path` redirects to the provider
(OAuth 2 with PKCE). The provider returns to `GET /auth/{provider}/callback`, which sets the
session cookie `__Host-archsim_session` (HttpOnly, Secure, SameSite=Lax) and the CSRF cookie
`__Host-archsim_csrf`, then redirects to `next` (a path on this site), or to
`/signin?error=state|denied|provider|disabled`.

Every change made with the session cookie must send `X-ArchSim-CSRF: <csrfToken>` (from
`GET /auth/me` or the CSRF cookie) along with the CSRF cookie, or it gets 403 before the API looks
at the path. The token is read from that header only, never from a form or query parameter.
Signing in sets the cookie for as long as the session lasts; when it is gone, `GET /auth/me` sets
a new one for the browser's session.

**Trying ArchSim without signing in (browser).** With `ARCHSIM_SANDBOXES=true` (sign-in on;
[ADR-0079](adr/0079-let-visitors-try-archsim-in-a-sandbox-without-signing-in.md)),
`GET /auth/config` answers `sandboxes: true` and the browser's `csrfToken`, which it also sets in
the CSRF cookie. `POST /auth/sandbox`, sent with that token as `X-ArchSim-CSRF` and the cookie,
makes a guest account (named "Guest", no email) that owns a new sandbox workspace, and signs the
browser in as the guest. The sandbox, the guest and everything in it are deleted 24 hours later. A
guest uses the sandbox as its owner, within its [limits](#limits), but makes no team workspaces,
API tokens, invitations or share links, accepts no invitation and does not rename the sandbox
(`403`). Signing in from a sandbox starts a normal personal workspace; the sandbox's projects are
not moved.

**API tokens (CLI, CI, MCP).** Send `Authorization: Bearer asim_pat_...`, with no cookie and no
CSRF header. A token acts as you, as a viewer if its scope is `read`, and only in its workspace if
it names one. A revoked, expired, mistyped or malformed token is refused with `401` wherever it is
sent, public endpoints included, so a client learns at once that its token is wrong; a request
with no token reaches public endpoints. The exception is the sign-in paths of a provider set up
here (`/auth/{provider}/login` and `/callback`), which Spring Security's OAuth2 login answers
first: a token sent there is not read.

With sign-in, `GET /.well-known/oauth-protected-resource/api/v1` (RFC 9728's address for the API;
the same document is at `/.well-known/oauth-protected-resource`) describes the API as a protected
resource: `{"resource": "<public URL>/api/v1", "bearer_methods_supported": ["header"],
"tls_client_certificate_bound_access_tokens": false}`. The web server passes
`/.well-known/oauth-protected-resource/**`, and nothing else under `/.well-known`, on to the API,
so the document is served at the address it names.

| Method | Path | Description |
| --- | --- | --- |
| GET | `/auth/config` | `{mode, providers, sandboxes, csrfToken}`; `csrfToken` is the token that starts a sandbox where sandboxes are offered, else null. Public. |
| GET | `/auth/me` | `{mode, kind (local, session or token), user {id, name, email, avatarUrl, guest, expiresAt}, workspaces [...], csrfToken}`. `guest` marks a sandbox's guest, whose account and sandbox are deleted at `expiresAt` (null for everyone else). 401 when signed out. |
| POST | `/auth/sandbox` | Starts a sandbox for a visitor who is not signed in (with `X-ArchSim-CSRF`): `201` with the guest as `/auth/me` describes them, and the session and CSRF cookies, which last as long as the sandbox. 404 where sandboxes are not offered, 409 for a browser signed in already, 429 after 5 starts per address in an hour, 503 (with `Retry-After`) while the server holds 500 guests. |
| GET | `/auth/{provider}/login` | Starts signing in (302 to the provider). `?next=` is where to land after. 429 after 30 starts per address in 10 minutes. |
| GET | `/auth/{provider}/callback` | The provider's return (302). |
| POST | `/auth/logout` | `204`; `?everywhere=true` ends every session of the account. |
| GET | `/workspaces` | Yours, with your `role`, `kind` (personal, team, sandbox) and limits (`maxConcurrentRuns`, `maxRunsPerHour`; null: the kind's). |
| POST | `/workspaces` | `{name}`: a team workspace you own. `201`. |
| GET, PATCH, DELETE | `/workspaces/{id}` | Read (members), rename (owners), delete a team workspace with all its projects and runs (owners; `default` and personal ones stay). |
| GET | `/workspaces/{id}/members` | Members with their roles. |
| PATCH, DELETE | `/workspaces/{id}/members/{userId}` | `{role}` (owners); remove someone (owners) or leave (yourself). A workspace keeps at least one owner (409). |
| GET, POST | `/workspaces/{id}/invitations` | Pending invitations; create one (owners of team workspaces) with `{role, email?, expiresInDays?}` (default 7, at most 30). The answer has the `token` once: share `<web address>/invite/<token>`. |
| DELETE | `/workspaces/{id}/invitations/{invitationId}` | Revoke. |
| POST | `/invitations/preview` | `{token}`: the workspace, role and who invited you. |
| POST | `/invitations/accept` | `{token}`: join (single use; an invitation with an email needs that verified email). |
| GET | `/tokens` | Your tokens that still work (`prefix`, never the secret). |
| POST | `/tokens` | `{name, scope: read \| write, workspaceId?, expiresInDays? (default 90; null: never)}`. The answer has the `token` once. |
| DELETE | `/tokens/{id}` | Revoke at once. |

Tokens cannot manage access (403): tokens, workspaces (making, renaming, deleting), who belongs to
a workspace and their roles (leaving included), or invitations (making, revoking, accepting). Do
that signed in.

```bash
export ARCHSIM_TOKEN=asim_pat_...        # Settings → API tokens
curl -s https://archsim.example.com/api/v1/projects -H "Authorization: Bearer $ARCHSIM_TOKEN"
```

### Limits

With sign-in (or `ARCHSIM_RATE_LIMITS=true`) each workspace kind has limits; a workspace's own
`maxConcurrentRuns` and `maxRunsPerHour` replace its kind's:

| Kind | Runs at once | Runs per hour | Largest run | Calibration replay | Projects | Stored | Seeds per group |
| --- | --- | --- | --- | --- | --- | --- | --- |
| personal | 2 | 60 | the server's | 20 s | 100 | 100 MB | 5 |
| team | 4 | 300 | the server's | 20 s | 500 | 250 MB | 5 |
| sandbox | 1 | 20 | 200,000 requests, 20 s | 20 s | 5 | 10 MB | 5 |

With the limits off (the default without sign-in, or `ARCHSIM_RATE_LIMITS=false`) nothing is
counted, a seed group may have 10 seeds, and only sandboxes keep their limits, all but runs per
hour.

"Stored" counts a workspace's projects' designs, the designs its runs simulate (each once), its
runs' reports and its share links' copies, as PostgreSQL stores them. A workspace that stores its
quota or more cannot make a project, save a design, start runs or make a share link (409) until
runs, projects or share links are deleted; renaming a project still works. A workspace passes its
quota only by the one write that found it below (about 5 MB at most) and by the reports of runs it
had queued ([ADR-0109](adr/0109-give-each-workspace-a-project-cap-and-a-quota-of-stored-bytes.md)).

Runs at once are counted across every worker: a run waits in the queue until its workspace has
room. Workers take every other workspace's queued runs before a sandbox's, and each workspace's
oldest run before anyone's second. A person may also start 300 runs an hour; sandboxes' runs count
against their address's 40 an hour and all sandboxes' 300 an hour. A limit per address counts an
IPv6 address by its /64. Starting runs past a limit answers 429 with `Retry-After`, and a batch is
refused whole. The counters live in the database (`rate_limits`), so every API instance shares
them.

The engine's routes (`/validate`, `/analyze`, `/export`, `/import`, creating, importing, saving,
duplicating or copying a project, and starting or rerunning runs) answer
`ARCHSIM_MAX_ENGINE_REQUESTS` requests at once, each with a design in memory; by default as many
as the API's heap holds ([.env.example](../.env.example); the hosting kit's figures are in
[deployment.md](deployment.md#1-a-server)). Another request waits a second for one to finish, then
gets 503 with `Retry-After: 1`. `/calibrate` replays on a thread of its own, at most one per
processor less one and no more than the heap holds, and is answered 503 with `Retry-After: 10`
when every one is busy. Every other route that reads a body takes up to 64 KB (413 beyond), 32
such requests at once. With the limits on, a person may send the engine's routes 600 requests a
minute, and a sandbox's guest sends bodies of up to 256 KB to any route
([ADR-0108](adr/0108-bound-the-engines-routes-by-slots-per-person-limits-and-a-sandbox-body-cap.md)).

## Share links

A share link is a frozen, read-only copy of one finished run's results that anyone with the link
can open in the web app at `/r/<slug>`, without signing in. It holds the report without request
traces, the objectives and the document from the run's input (the document is for "Open a copy";
the public answer leaves it out), and the project's name. Every address (`scheme://...`) in a
calibration or a measured input's provenance record is written `(address hidden)`. The copy does
not change when the design does, and stays when the run or project is deleted, until the link
expires or is revoked. Revoking deletes the copy at once, and the API deletes an expired link's
copy within about an hour; the link stays in the lists, `expired`. Slugs are 128 random bits in
base62 (22 characters).

| Method | Path | Description |
| --- | --- | --- |
| POST | `/runs/{runId}/shares` | Editors: `{title?, expiresInDays? (default 30, at most 365; null: never)}`. `201` with `{id, slug, path: "/r/<slug>", url (when ARCHSIM_PUBLIC_URL is set), title, projectId, runId, createdBy, createdAt, expiresAt, revokedAt, viewCount, resultDigest, reportVersion, status: active \| expired \| revoked}`. 409 unless the run succeeded, or when its workspace stores its quota or more ([Limits](#limits)). |
| GET | `/projects/{id}/shares` | Viewers: the project's links, newest first, revoked and expired ones included. |
| GET | `/shares` | Viewers: every link of the workspace (`?workspace=`), including those whose project was deleted. |
| DELETE | `/shares/{id}` | Editors: revoke at once (`204`); the stored copy is deleted. |
| GET | `/public/shares/{slug}` | No sign-in. `{slug, title, projectName, runLabel, scenarioName, createdAt, expiresAt, payloadVersion, reportVersion, resultDigest, objectives, report, canCopy}`; `?view=false` does not count a view (link previews). 404 alike for unknown, expired and revoked links; `Cache-Control: no-store`, `X-Robots-Tag: noindex`. With the limits on, 60 answers a minute per address (429 with `Retry-After`). |
| POST | `/projects/from-share` | `{slug, name?}`: "Open a copy", a new project in the request's workspace (editors) from the shared design. `201` with the project. |

## Review: comments, sign-offs and history

Anyone in a project's workspace reads, comments, resolves threads and signs off, viewers included;
editors also change the design. Authors edit and delete their own comments, and owners may delete
any. A `read` token only reads (403 on these changes). People outside the workspace get 404, as
for its projects.

| Method | Path | Description |
| --- | --- | --- |
| GET | `/projects/{id}/comments` | Oldest first; replies carry `parentId`. Filters: `anchorKind`, `anchorId`, `runId`. Each has `author`, `resolvedAt`/`resolvedBy` (on a thread's first comment), `detached` (its part or run is gone from the saved design), `canEdit`, `canDelete`. |
| POST | `/projects/{id}/comments` | `{anchorKind: node \| edge \| project \| run, anchorId?, runId?, parentId?, body (≤ 4000)}`. `anchorId` is the node or edge id in the document, or the run id. A reply (`parentId`) joins its thread's part. `201`. |
| PATCH, DELETE | `/comments/{id}` | `{body}` (author); delete (author or owner; a thread's first comment takes its replies). |
| POST | `/comments/{id}/resolve` | `{resolved: true \| false}`: resolve or reopen the thread the comment is in. Returns its first comment. |
| POST | `/runs/{id}/signoffs` | `{decision: approved \| changes_requested, note? (≤ 2000)}` on a succeeded run (409 otherwise). Records the project's current `revision` and the run's input and result digests. `201`. |
| GET | `/runs/{id}/signoffs`, `/projects/{id}/signoffs` | Newest first. `stale` once the design was saved again since (`currentRevision` > `projectRevision`). |
| DELETE | `/signoffs/{id}` | Withdraw your own sign-off. |
| GET | `/projects/{id}/activity`, `/workspaces/{id}/activity` | The history, newest first: `{items, nextBefore}`; pass `?before=<nextBefore>` for older ones (`limit` 1–200, default 50). Each event has `action` (`project.update`, `run.create`, `comment.resolve`, `signoff.create`, `member.role` ...), `targetKind`/`targetId`, `projectId`, `actor` and `actorKind` (user, token, system), `meta`, and `ip` for owners only. |

Every change to a project, its runs, comments and sign-offs, and to a workspace's members and
invitations, writes its history row in the same transaction as the change. A project's history
outlives the project, in its workspace's history. Each row is kept `ARCHSIM_HISTORY_DAYS` (365)
days.

## Compare

| Method | Path | Description |
| --- | --- | --- |
| GET | `/compare?a={runId}&b={runId}` | Both runs must have succeeded. Returns `labels`, `provenance`, `inputDiff` (path, label, a, b), `kpis` (value, delta, relative delta, verdict better/worse/same), per-part rows (`nodes`), each run's `bottleneck`, `explanations`, `warnings` (different seeds or engine versions) and both runs' `timeseries`. |

## Walkthrough with curl

```bash
API=http://127.0.0.1:8000/api/v1
wait_run() {  # poll until the run leaves queued/running
  while :; do
    s=$(curl -s "$API/runs/$1" | jq -r .status)
    [ "$s" = queued ] || [ "$s" = running ] || break
    sleep 1
  done
  echo "$1: $s"
}

# 1. Create a project from the starter example
PID=$(curl -s -X POST $API/projects -H 'content-type: application/json' -d '{"exampleId": "cache-aside-starter"}' | jq -r .id)

# 2. Run two scenarios (returns at once with status "queued")
A=$(curl -s -X POST $API/projects/$PID/runs -H 'content-type: application/json' -d '{"scenarioId": "one-api-replica"}' | jq -r .id)
B=$(curl -s -X POST $API/projects/$PID/runs -H 'content-type: application/json' -d '{"scenarioId": "three-api-replicas"}' | jq -r .id)

# 3. Poll until finished
wait_run $A; wait_run $B
curl -s $API/runs/$A | jq '{status, summary}'

# 4. Fetch the full report and its findings
curl -s $API/runs/$A/report | jq '.findings[] | {severity, title}'

# 5. Compare the two runs
curl -s "$API/compare?a=$A&b=$B" | jq '{inputDiff, explanations}'

# 6. Reproduce run A from its stored input and seed
R=$(curl -s -X POST $API/runs/$A/rerun | jq -r .id)
wait_run $R
curl -s $API/runs/$R | jq -r .resultDigest
curl -s $API/runs/$A | jq -r .resultDigest      # same value, on the same engine

# 7. Export and re-import
curl -s $API/projects/$PID/export -o starter.archsim.json
curl -s -X POST $API/projects/import -H 'content-type: application/json' --data-binary @starter.archsim.json | jq '{id, name}'
```

## Stability

Paths are versioned (`/api/v1`); a breaking change goes to `/api/v2`. Reports carry
`reportVersion` and documents carry `schemaVersion`.
