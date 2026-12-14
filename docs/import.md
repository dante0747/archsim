# Importing a design

Start from what you already run, or from what you have drawn: a docker-compose file, Kubernetes
manifests, a Terraform plan, a Mermaid flowchart or a C4 diagram become an ArchSim design plus an
**import report**. Infrastructure files say what runs and how big it is; they rarely say who calls
whom, and never how fast anything is. A diagram is the opposite: it says who calls whom and little
else. So the import maps what the text states, marks every number it set as **assumed** (with where
it came from), lists what it guessed and what it ignored, and suggests links instead of inventing
them. Service times, hit ratios and timeouts start at ArchSim's illustrative defaults;
[calibration](calibration.md) can replace them with measurements.

```bash
archsim import compose docker-compose.yml -o design.json --report import-report.json
archsim import k8s manifests.yaml -o design.json
terraform show -json plan.out > plan.json && archsim import terraform plan.json -o design.json
archsim import mermaid docs/rfc-42.md -o design.json
archsim import c4 docs/architecture/containers.puml -o design.json
```

In the web app, **Import from compose, Kubernetes, Terraform, Mermaid, C4…** is in the editor's
⋯ menu and command palette. It recognizes the format of a file you choose, shows the report, and
replaces the current design when you apply it (Ctrl Z undoes it). The API does the same with
`POST /import` ([api.md](api.md)). Nothing is sent anywhere: the API reads only the text you
give it.

## The import report

| Field | What it holds |
| --- | --- |
| `mapped` | What the file states: settings read from it (replicas, CPU and memory, storage, connection limits, autoscalers), the resources a Terraform plan names, and the parts of ArchSim's own exports. |
| `guessed` | Choices the import made without the file saying so, each with its reason. Check these: a part's type and technology taken from its image name ("db: Database (postgresql), because 'postgres:16' is a postgresql image"), an image that became a plain service, links inferred from `depends_on` or a URL in the environment, a cache's miss link, a load balancer's targets in a Terraform plan, the Clients part (and a load balancer in front when there are several entry points), a Kubernetes cluster part, read replicas counted from pods, memory at idle lowered to fit a small memory limit. |
| `ignored` | What has no counterpart in a design (volumes, networks, health checks, IAM roles, log groups...) or could not be attached: a Service whose selector matches no workload, an autoscaler metric other than CPU, a read replica or node pool whose source is not in the plan. |
| `suggestions` | Links the import did not add because the file does not say (Terraform rarely does): `{source, target, reason}`. |
| `issues` | Validation of the imported design: errors to fix before a run, warnings. |

Every number the import set carries provenance `assumed`, with `source` ("imported from
docker-compose") and, where it was derived, a `note` (`deploy.replicas`, "not set: Docker Compose
runs one container", "from instance type db.r6g.large (link)"). The inspector shows it next to
the setting.

Text that is not the format (YAML or JSON that does not parse, a list where a mapping belongs,
nesting too deep to read) is refused with what was expected: exit code 2 from `archsim import`,
422 from `POST /import`. The CLI reads UTF-8, and UTF-8 or UTF-16 with a byte order mark (what
`terraform show -json > plan.json` writes in Windows PowerShell 5.1).

## What each format maps

**Images (docker-compose and Kubernetes).** A container becomes a database, cache, queue or load
balancer only when its image's whole name is that technology's image or a common distribution of
it, for example `postgres`, `postgis/postgis`, `timescale/timescaledb-ha`, `bitnami/postgresql`;
`mysql`, `mariadb`, `mcr.microsoft.com/mssql/server`; `mongo`, `cassandra`, `scylladb/scylla`,
`couchbase/server`, Elasticsearch and OpenSearch; `redis`, `redis/redis-stack-server`, `valkey`,
`memcached`, `varnish`; `apache/kafka`, `confluentinc/cp-kafka`, Redpanda, `rabbitmq`, `nats`;
`nginx`, HAProxy, Envoy, Traefik and Kong. The registry host, tag and digest do not matter.
Exporters, web UIs, admin consoles, migration jobs and clients named after a technology
(`kafka-ui`, `mongo-express`, `postgres-exporter`, `acme/postgres-migrations`, `pgadmin4`,
`adminer`) become plain services and are never taken as the entry point; so does any other image
(`ghcr.io/acme/server` is not SQL Server).

**docker-compose.** `deploy.replicas` (or `scale`; one container when neither is set, as Compose
runs it), `deploy.resources.limits` and a PostgreSQL or MySQL connection limit in the command
are read. Links come from `depends_on` and from environment values that are URLs naming another
service (`DATABASE_URL=postgresql://db:5432/app`); each is listed as a guess with read and write
requests assumed.

**Kubernetes.** Deployments, StatefulSets, DaemonSets and Knative Services become parts by image.
The import reads `spec.replicas` (one pod when unset, or the autoscaler's minimum), resource
requests as written (except the placeholder requests of ArchSim's own manifests, marked
`archsim.dev/node`), StatefulSet storage, Ingresses (a gateway routing to its backends) and
ExternalName Services (third-party APIs). HorizontalPodAutoscalers give min, max, scale-up period
and the CPU target: `targetCPUUtilizationPercentage` (autoscaling/v1) or the CPU `Resource`
metric (v2); with no metric at all, Kubernetes' default of 80%. That target becomes the part's
`targetUtilization`, which ArchSim's autoscaler compares with the share of busy workers or, when
the replica has a CPU size, the share of its CPU in use, whichever is higher. It has no memory or
custom signal, so memory and custom metrics are listed under `ignored`. A Service attaches to the
workload whose pod labels its selector matches. Links come from container environment URLs that
name a Service. The manifests do not describe nodes, so a Kubernetes cluster part with the
default node pool is added and listed as a guess; services run on it by their platform, and it is
never linked.

**Terraform** (the JSON of `terraform show -json`, plan or state). Mapped resources: on AWS
`aws_db_instance` (and read replicas), `aws_rds_cluster` and its instances, `aws_dynamodb_table`,
`aws_elasticache_cluster` and `_replication_group`, `aws_lambda_function`, `aws_ecs_service`,
`aws_sqs_queue`, `aws_msk_cluster`, `aws_lb`/`aws_alb`, `aws_api_gateway_rest_api`,
`aws_apigatewayv2_api`, `aws_cloudfront_distribution`, `aws_eks_cluster` and node groups; on GCP
`google_sql_database_instance`, `google_redis_instance`, `google_pubsub_topic` and
subscriptions, `google_cloud_run_service` (v1 and v2), `google_container_cluster` and node pools;
on Azure PostgreSQL and MySQL flexible servers, `azurerm_redis_cache`, Service Bus queues and
topics, function apps, `azurerm_kubernetes_cluster` and `azurerm_application_gateway`. Instance
types become CPU and memory from the providers' published sizes (AWS `db.r6g.large` -> 2 vCPU,
16 GiB; GCP `db-custom-2-7680`; Azure `Standard_D4s_v5`); an unknown type is listed for you to
size. An AWS part also keeps its type as `instanceType`, so a price snapshot prices it as that
type. Links the code states are added: a Lambda event source mapping links the queue it names
(by exact address: `aws_sqs_queue.orders`, never `aws_sqs_queue.orders_dlq`) to its function.
Plans rarely say what a load balancer routes to, so it is linked to the services nothing else
calls, and a CDN's misses go to the only load balancer; both are listed as guesses. Everything
else is a suggestion; a Kubernetes cluster is never suggested as a caller or a target.

**Mermaid** (ADR-0140: [build a design from an architecture
diagram](adr/0140-build-a-design-from-an-architecture-diagram.md)). A flowchart (`flowchart`,
`graph` or `flowchart-elk`), alone or in a markdown file such as an RFC: the first `mermaid` block
that is a flowchart is read, and its front matter's `title` names the design. Each node is a box:
its text's first line is the part's label, and its further lines (`Orders DB<br/>PostgreSQL`), like
words in parentheses, say what it runs. What a box is, each listed as a guess with its reason, in
this order:

- A cylinder (`db[(Orders DB)]`, or `@{shape: cyl}`) is a database, or the cache or queue its
  words name (a cylinder naming Redis is a cache).
- The infrastructure its words name makes it that part: PostgreSQL, MongoDB, DynamoDB, Redis,
  Kafka, SQS, Nginx, an API gateway, Stripe, Twilio, S3, a mobile app, a browser. Beside a role
  (`Order consumer (Kafka)`, `Mobile app backend`) it makes a service that uses it.
- A box naming monitoring, logging, tracing or CI/CD (Prometheus, Grafana, Jaeger, Jenkins) is not
  on the request path and is ignored, unless a role follows the word (`Logging API`).
- Otherwise its words say its kind: users or clients, a load balancer or gateway, a queue or topic,
  a cache, a database or store, something external. A role after the kind's word makes a service
  (`Users service`, `Queue worker`), not before it (`Admin users`, `Job queue`).
- A box nothing names is a service. A language (Java, Go, Python) names a service's technology,
  never a box's kind; a function or Lambda is a serverless service.

The words are data:
[diagram-words.json](../archsim-engine/src/main/resources/io/archsim/engine/imports/diagram-words.json).
Each arrow is a link from its tail to its head, carrying reads and writes (a guess); a cache's link
leaves its miss port and carries reads. A line without an arrowhead (`---`), a two-way arrow
(`<-->`), an arrow out of a database, and an arrow out of a cache to anything but a store or a CDN's
origin are suggestions to confirm instead; an arrow into clients is ignored. Subgraphs are groups,
not parts, and styling is skipped. A statement the import cannot read is listed under `ignored`, and
the rest is still read. Clients drawn are kept when they send to a part; when none is, the import
adds them at the entry point. A diagram sets no number, not even one written on an arrow: sizes,
timeouts, service times and the workload are ArchSim's defaults. A flowchart with more boxes or
arrows than a design holds parts (200) or links (1,000) is refused. A Mermaid C4 diagram is read as
C4 (below); other Mermaid diagrams (sequence, class) are refused with what was found.

**C4** (ADR-0140). A C4 model diagram in C4-PlantUML's macros, or a Mermaid C4 diagram (`C4Context`,
`C4Container`, ...; the `mermaid` format reads those too), alone or in a markdown file's code block.
`Person`, `System`, `Container` and `Component`, with their `Db`, `Queue` and `_Ext` forms, are
boxes, read as a flowchart's are: a person is clients, a `Db` a database, a `Queue` a queue, an
`_Ext` element a third party unless its words name another part, and a container's technology
(`"Java and Spring MVC"`, `$techn="PostgreSQL"`) is read before its label. A person who uses only
client apps (a single-page app, a mobile app) is left out: the apps send the requests. `Rel` and its
directions are links from their first element to their second; `Rel_Back` is the arrow it draws,
from its second element to its first; `BiRel` is a suggestion. Boundaries and deployment nodes are
groups, and layout, styling and tags are skipped; a macro it does not know is listed under
`ignored`. `title` names the design, and the report's source is `C4` whichever format read it. A
diagram with more elements or relations than a design holds parts or links is refused, and one with
none.

For a diagram no importer reads (Excalidraw or Miro JSON, draw.io, a picture of a whiteboard),
the MCP server's `design_from_diagram` prompt has an agent build the design by the same rules
([AI agents](agents.md)).

## A design that runs

The import finishes the design so it validates and simulates, and lists each step as a guess:

- **Entry point.** One Clients part sends to the entry: a published proxy (Compose), a
  LoadBalancer Service or an Ingress (Kubernetes), a load balancer or CDN (Terraform), else the
  load balancer or service nothing calls. Clients send to one part, so several entries get a
  load balancer in front of them. Never a Kubernetes cluster part, never a tool.
- **Cache misses.** When every service that uses a cache also calls one database, the design
  is cache-aside: those services' links to the database get reads only on a cache miss
  (Redis never calls PostgreSQL). Otherwise the cache's miss port links to the database its
  callers use (when there is exactly one), or to the only database in the design. ArchSim's
  own exports carry the link settings (`!on-miss`, `!carry-on` after a link in
  `archsim.calls`), so they come back as they were.
- **Small memory limits.** ArchSim assumes 256 MiB per replica at idle. A smaller limit (a 256M
  container, a 128 MB function) would leave no room for a single request, so memory at idle is
  set to half the limit, noted, and listed.

## Round trip

ArchSim's exports carry what an import needs to give the design's structure back: each part's
id, type and technology, outgoing links (with port and request types), replicas, autoscaling
(min, max, target utilization; on Kubernetes also the scale-up period), platform and runtime,
and the parts nothing deploys (the Clients part and Kubernetes clusters, with their settings;
client groups such as a mobile app are left out, and the import guesses one Clients part). They travel
as Compose labels (`archsim.node`, `archsim.technology`, `archsim.calls`, `archsim.runtime`,
`archsim.platform`, ...), Kubernetes annotations (`archsim.dev/node`, `archsim.dev/technology`,
`archsim.dev/calls`, `archsim.dev/runtime`, `archsim.dev/platform`, `archsim.dev/type`; a
Knative Service's replicas as `autoscaling.knative.dev/initial-scale`), and an `x-archsim` block
(Compose) or a `<name>-archsim` ConfigMap (Kubernetes, safe to delete). `archsim.calls` lists
`target[/port][:types]`, for example `db/miss:read,queue:write`. An export imported again gives
the same parts, types, technologies, replicas, autoscaling and links, with no guesses; the
engine's tests check this for every template, in both formats.

The Mermaid export comes back too, by its shapes (one per kind of part), its captions
(`Orders API · Java · ×3`: the technology, replicas or autoscaling range, serverless, a
database's shards and read replicas) and its link labels (`reads 300ms`, a cache's `miss`); its
numbers are marked assumed, imported from Mermaid, and the import adds no link it does not draw.
It carries less: part ids become Mermaid ids (`orders-db` is `orders_db`), every kind of client is
drawn alike, and a cache's shards, the link settings (a cache-aside link's reads only on a miss,
which the import guesses and lists) and the workload are not drawn. A design whose clients only
read, or only write, needs its workload's read ratio set again. The engine's tests import the
Mermaid export of every template and compare the parts, kinds, technologies, sizes and links.

It is not the same design, and it does not simulate the same. Not carried: service times, cache
hit ratios and TTLs, link timeouts and retries, workers per replica and queue sizes, connection
limits (Compose carries PostgreSQL's and MySQL's only, Kubernetes none), load balancer policies,
cold starts, part labels (a part takes its id), the workload, scenarios and objectives; these
come back as ArchSim's defaults. CPU and memory left to auto-size come back fixed at the sizes
the export wrote. The cache-aside starter's p95, for example, more than doubles after a round
trip with the same workload. Keep the original design, or calibrate again, when the numbers
matter.

## Limits

- Only what the files state: no call graph beyond links and URLs, no latency, no traffic. Use
  calibration, or set them by hand.
- Helm charts and Kustomize overlays must be rendered first (`helm template`, `kubectl kustomize`);
  HCL is not read, only `terraform show -json`.
- Image matching is by the image's whole name; a custom PostgreSQL image named `acme/db` becomes a
  service (listed as a guess). Replace that part in the editor.
- Terraform target groups and listeners are not read: check the load balancer links the import
  guessed.
- The sample files in `parity/fixtures/import/`, which the engine's tests import, are written in
  the style of common examples; they are not real deployments.
