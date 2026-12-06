# Performance

How fast the engine answers, measured on one laptop (11th Gen Intel Core i7-1165G7, 8 logical
CPUs, Windows 11, Java 25). Rerun it on your machine before quoting it:

```bash
./gradlew :archsim-engine:speed -Parchsim.speed.out=benchmarks/perf/java-port.json
```

## Full simulation

Every template as shipped (its own traffic shape and duration, no scenarios), best of 5 runs after
a warm-up run in the same JVM, on 2026-11-09 with engine 1.0.0 (`benchmarks/perf/java-port.json`):

<!-- the table below is filled from benchmarks/perf/java-port.json -->
| Template | Wall time | Requests | Simulated requests per second |
| --- | --- | --- | --- |
| auth-token-introspection | 1.9 s | 112,701 | 58,165 |
| black-friday-kubernetes | 1.6 s | 107,990 | 66,896 |
| cache-aside-starter | 0.3 s | 23,980 | 88,510 |
| cdn-video-streaming | 1.1 s | 149,940 | 132,568 |
| cqrs-kafka-read-model | 2.2 s | 102,483 | 47,426 |
| flash-sale-order-flow | 1.8 s | 107,976 | 60,138 |
| iot-cassandra-quorum | 1.3 s | 99,869 | 78,058 |
| kafka-order-pipeline | 0.5 s | 54,106 | 110,021 |
| kubernetes-pods-pending | 1.3 s | 108,476 | 82,986 |
| kubernetes-shared-pool | 2.1 s | 110,391 | 53,749 |
| llm-rag-assistant | 0.1 s | 5,975 | 40,365 |
| microservices-call-chain | 1.3 s | 60,115 | 47,274 |
| mongodb-hot-shard | 2.2 s | 111,811 | 50,046 |
| mysql-replica-lag | 1.2 s | 89,666 | 73,159 |
| nats-live-telemetry | 2.0 s | 99,869 | 50,290 |
| notification-fanout-quotas | 0.2 s | 4,875 | 27,462 |
| public-api-slow-dependency | 2.0 s | 134,825 | 66,449 |
| queueing-lab | 0.1 s | 24,154 | 315,962 |
| retry-storm-ttl-cache | 1.2 s | 103,083 | 84,616 |
| right-size-catalog-api | 1.5 s | 107,845 | 73,957 |
| search-opensearch-catalog | 2.5 s | 111,811 | 43,957 |
| serverless-burst | 1.0 s | 95,689 | 92,869 |
| serverless-image-pipeline | 1.0 s | 43,761 | 42,704 |
| social-feed-hot-key | 1.9 s | 119,888 | 64,793 |
| sqlserver-saas-blocking | 2.1 s | 134,462 | 64,281 |

All 25 templates take 34 s together. Each run is single-threaded; a worker runs
`ARCHSIM_MAX_CONCURRENT_RUNS` runs at once, each on a thread of its own
([ADR-0053](adr/0053-simulate-runs-in-the-java-apps-worker-role.md)), and a breaking-point sweep
runs its steps in parallel. A run of about 6 million requests (10,000 req/s for 10 minutes) has
not been timed yet.

For what-if questions while editing, `/analyze` gives an
[instant estimate](simulation-model.md#instant-estimate-estimate) from queueing formulas in about a
millisecond.

## Sampled mode

For a steady load (a constant rate, no scheduled faults) that runs much longer than it needs to
settle, sampled mode simulates the warm-up and a steady sample (at least 10 s and 50,000 arrivals),
checks that the sample is stationary, and answers the whole run from it
([simulation model](simulation-model.md#sampled-mode-opt-in)). Ramps, bursts, traces, faults and
samples that are not steady are simulated whole. It is opt-in: `archsim run --sampled`, the MCP
`simulate` tool's `mode`, the API's `mode: "sampled"`, and "Quick check (estimated)" in the web
app.

Sampled against full on every template, each at its base rate as a constant load for 10 minutes
(no faults, no scenarios). Measured on the Python engine 0.10.0, before the Java port carried the
same sampling rules over (`benchmarks/perf/sampled-validation.json`):

| Template | req/s | Answered by | p95 full / sampled | p95 error | Throughput error | Wall full / sampled |
| --- | --- | --- | --- | --- | --- | --- |
| black-friday-kubernetes | 300 | sample | 377.8 / 377.8 ms | 0.0% | +0.5% | 75 / 24 s |
| cache-aside-starter | 400 | sample | 104.3 / 106.4 ms | +2.0% | +0.5% | 86 / 18 s |
| iot-cassandra-quorum | 2,500 | sample | 12.3 / 12.0 ms | -2.0% | +0.1% | 688 / 34 s |
| queueing-lab | 200 | sample | 33.7 / 33.7 ms | 0.0% | -0.2% | 16 / 7 s |
| retry-storm-ttl-cache | 900 | sample | 164.4 / 164.4 ms | 0.0% | -0.1% | 193 / 23 s |
| kafka-order-pipeline | 400 | whole run (sample not steady) | 29.9 ms | - | - | 72 / 85 s |
| mongodb-hot-shard | 2,000 | whole run (overloaded, 70% success) | 518.6 ms | - | - | 754 / 807 s |
| kubernetes-pods-pending | 120 | whole run (too slow to sample: 50,000 arrivals take most of the run) | 68.8 ms | - | - | 29 / 29 s |
| kubernetes-shared-pool | 100 | whole run (same) | 82.2 ms | - | - | 40 / 40 s |
| serverless-burst | 150 | whole run (same) | 92.6 ms | - | - | 31 / 30 s |

On that engine every sampled answer was within ±5% of the full run, and the largest p95 difference
was 2%. Two runs were refused because their samples were not steady (kafka-order-pipeline's backlog
grew; mongodb-hot-shard was overloaded), which cost the sample's time on top of the full run (7 to
19% there).

The table has not been measured again on the Java engine, and one row no longer holds. On engine
1.6.4, kafka-order-pipeline at 400 req/s for 10 minutes is answered from a 125 s sample: its busiest
part, the orders topic, is 61% busy, and the p95 is the full run's, 28.2 ms. mongodb-hot-shard is
still simulated whole, now at its base rate of 2,800 req/s.

Sampled mode stays **opt-in**: the web app offers it as "Quick check (estimated)" and labels its
reports "Estimated", with charts that say they cover only the sample; full runs stay the default.
