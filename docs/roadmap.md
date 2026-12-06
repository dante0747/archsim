# Roadmap

Open directions, each with the seam in the code it would build on. Nothing on this page is
implemented; what has shipped is in [features](features.md). Priorities are open for discussion in
issues.

## More component behaviour

Each is a new component type or setting ([adding a component type](extending-components.md)):

- Object storage with throughput limits and size-dependent latency. Today it is an external API:
  latency and limits only.
- API gateway authentication cost.
- Service discovery and DNS latency, with caching.
- A circuit breaker that opens and closes. Today the load balancer has Envoy-style request limits
  only.
- Regions and zones, with cross-region latency.
- Failures beyond the three scheduled kinds (outage, slowdown, link latency): instance crashes,
  partitions, random failures.
- Parallel fan-out calls from a service.
- A client deadline across retries, and retry budgets.
- Health checks and failover.
- Deadlocks and range locks, vacuum and compaction pauses, consumer group rebalancing, DynamoDB
  adaptive capacity.

## Right-sizing from a run

Suggest cheaper instance types from a run's measured CPU and memory, apply them in one click, and
check the result over several seeds. Seam: sizing already reports each part's needs against its
instance (`SizingSummaries`).

## Nested architectures

A node that holds its own graph ("payments subsystem"), its ports mapped to inner nodes, and a way
to move between levels in the editor. Seam: node ids and the separate `layout` section leave room
for a `children` graph per node. The engine would flatten nested graphs before simulating.

## Grafana export

A run's time series as a Grafana dashboard or data source. Seam: reports already hold bucketed time
series with a fixed `bucketS`, which map onto panels.

## MCP over HTTP

The MCP server speaks stdio only ([AI agents](agents.md)). An HTTP transport needs authentication
before it is exposed beyond localhost.

## Worker wake-ups

An idle worker checks the queue once a second ([run lifecycle](architecture.md#run-lifecycle)). If
one database becomes the limit, a broker (Redis, NATS) could wake workers instead.

## Larger models

Each run simulates on one thread ([performance](performance.md)). For larger models: run
independent scenarios or seeds on several threads, or use common random numbers so that a
comparison needs fewer simulated requests.
