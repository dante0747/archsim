# Template review

The built-in templates (`examples/*.json`) are the first designs most people simulate, so a
modelling mistake in one of them is the fastest way to lose the engineers ArchSim wants to
convince. This page is the checklist outside experts use to review them, and where their
sign-off goes. Each template's section says what it shows, the modelling choices to judge and
the questions for reviewers.

Several templates tell their story in numbers the request path never sees: queue lag and message
age, dropped or dead-lettered messages, replica lag and stale reads, a provider's refused calls.
A planned outage or a provider's 429s make none of your own parts saturated, so a run can say "No
component is saturated" while a critical fault-impact or throttling finding carries the story.
The sections say where to look. Figures quoted below come from runs with each template's own
seed; an engine change can move them, so trust a fresh run over this page. The engine limits
the templates run into are listed in
[IMPLEMENTATION_STATUS.md](../IMPLEMENTATION_STATUS.md#limits-the-templates-run-into).

## How to review a template

1. Read the template's section, then open the template and press Simulate on each scenario, or
   run each one from the [command line](getting-started.md#the-command-line):

   ```bash
   archsim run examples/<template>.json --scenario <scenario>
   ```

2. Go through the checklist and the "For reviewers" questions. Judge the design as you would a
   design review at work: would you build it like this, and do the numbers look like your
   production systems?
3. If you agree, send your "Reviewed by" line (name, role, date) back to whoever shared this
   checklist with you. It is added here, and the template's card then shows "Reviewed by ..."
   (`reviewedBy` in `apps/web/src/components/templates/templates-meta.ts`).
4. If you disagree, reply with what you would change instead.

Nothing is signed yet.

## Checklist (applied to every template)

- **Request path.** Each link carries only the request types that take it, and a service calls
  its dependencies in the order real code would (write the database, then invalidate the cache;
  write the order, then charge the card).
- **Cache pattern.** Redis, Valkey and Memcached cannot read a database themselves, so they are
  cache-aside: the service looks the key up, reads the data store itself on a miss
  (`readsOnMiss`) and writes the value back, and a failed lookup counts as a miss
  (`continueOnFailure`), so reads fall back to the store. Writes invalidate the key when they
  change what is cached. Only CDN- or Varnish-style caches read through.
- **Pools, queues and timeouts.** Pool sizes are what the technology would really run with. A
  timeout times its attempts, plus backoff, fits inside the caller's own timeout. Queues do not
  wait longer than the client does, unless the template is about exactly that.
- **Retries and fallbacks.** Retries only where the operation is idempotent (or carries an
  idempotency key), within the budget above.
- **Sizes and prices.** Each part is plausible on the AWS instance type it is priced as, for the
  load it gets.
- **Copy.** The description, the scenario names and descriptions, and the card's one-line insight
  (`templates-meta.ts`) say what the simulation shows.

## Cache-aside web API (starter): `cache-aside-starter`

Clients, a load balancer, two API replicas, Redis and PostgreSQL at 400 req/s.

**Checked.** Redis is cache-aside: the API looks reads up (250 ms timeout, carries on if Redis
fails), reads PostgreSQL on a miss and writes the value back; writes go to PostgreSQL first, then
invalidate the key. Timeouts nest: the client's 2 s covers the API queue (500 ms) plus the
PostgreSQL link (1.5 s, above the database's 1 s pool wait). On AWS: load balancer t4g.micro, API
2 x c6g.xlarge, Redis cache.t4g.micro, PostgreSQL db.m6g.large.

**For reviewers.** Four worker threads per 4-vCPU API replica is low for thread-per-request; it is
what makes one replica saturate at 400 req/s, the beginner lesson. Is an 80% hit ratio with a
60 s TTL a fair default for a web API?

Reviewed by: ______________________ (name, role, date)

## Black Friday on Kubernetes: `black-friday-kubernetes`

Checkout behind Kong with HPA autoscaling, a Redis catalog cache, PostgreSQL with two read
replicas and a payments API, under a ramp from 300 to 1,500 req/s.

**Checked.** Request paths (reads: catalog cache, then PostgreSQL on a miss; writes: the order
row, then the payment), the cache pattern, payment timeouts and retries, the HPA (3 to 14 pods,
60% target, 15 s interval, 20 s pod start), the rate limit, replica lag.

**Modelling choices.**
- The payment call makes 2 attempts of 1,200 ms with 100 ms backoff (2.5 s), inside the
  shoppers' 3 s; the payments p99 is about 1.1 s. The link's label says the retry needs an
  idempotency key.
- PostgreSQL replicas replay a write at 0.15 of its execution time (about 1.4 ms of a 9 ms
  checkout), not the engine's default half: WAL replay skips parsing, planning and client round
  trips.
- The gateway's 2,000 req/s limit is above the 1,500 req/s peak, so it never acts. "Gateway rate
  limit 900 req/s" turns away about one shopper in six that the autoscaled checkout could have
  served, and the queueing while pods start is unchanged.

**For reviewers.** The baseline misses its 500 ms p95 objective while the pods catch up (about
40 to 65 s into the ramp). Is a 20 s pod start fair for a Go service? Is a 3 s client timeout
realistic for a checkout that calls a payments provider?

Reviewed by: ______________________ (name, role, date)

## IoT telemetry on Cassandra: `iot-cassandra-quorum`

Devices write telemetry through Envoy to a Go ingest service and a 6-shard Cassandra ring with
replication factor 3, at 2,500 req/s, 95% writes.

**Checked.** The consistency model (an operation waits for the fastest, second-fastest or
slowest of three independently sampled replica times), device retries (one retry; Cassandra
writes are idempotent upserts, so it is safe), timeouts (devices 1 s, ingest to ring 500 ms,
equal to the ring's queue timeout), pool sizes. The chaos scenario slows the whole ring, as a
compaction storm would: a fault targets a whole part, so one slow replica cannot be simulated.

**For reviewers.** At ALL the ring's CPU is 86% busy against 40% at QUORUM, because the engine
holds the operation's CPU for the slowest replica's time (see
[engine gaps](../IMPLEMENTATION_STATUS.md#limits-the-templates-run-into)). In the compaction storm, Ingest is named the
bottleneck: its workers wait on the slow ring and its queue overflows. Would you call the ring
the cause?

Reviewed by: ______________________ (name, role, date)

## Async order pipeline with Kafka: `kafka-order-pipeline`

A Node.js API reads order status from PostgreSQL and publishes new orders to Kafka; a fulfillment
service consumes them, writes PostgreSQL and sends a confirmation e-mail. 400 req/s with a 15 s
burst to 1,600.

**Checked.** Partitions against consumers, per-message work, the API's capacity in the burst,
retries (e-mail: 3 attempts; messages: 3 deliveries), timeouts.

**Modelling choices.**
- The API runs 4 Node.js processes per replica (cluster mode, one per vCPU). With one event loop
  per replica, about a quarter of all requests fail.
- 10% of requests are orders (40/s, 160/s in the burst), on 16 partitions with 16 consumers. Each
  order holds its partition for about 240 ms (fulfillment's own work, the PostgreSQL write, a
  120 ms e-mail call), so the lag peaks in the burst and drains after it.
- Orders are keyed by order id (key skew 0), so partitions get even shares.
- Fulfillment has 24 workers on each of its 2 replicas, so even the scenarios' 32 consumers are not
  capped by its threads.

**For reviewers.** In the burst, orders wait about 21 s for a consumer (p95), against the
template's 10 s freshness objective. Would you send the confirmation e-mail inline in the
consumer, or hand it to its own queue? Are 16 partitions a fair default for an orders topic at
this rate?

Reviewed by: ______________________ (name, role, date)

## Kubernetes spike: pods wait for nodes: `kubernetes-pods-pending`

A Java API on a two-node cluster with the HPA and the cluster autoscaler; traffic jumps from 120
to 450 req/s for 220 s.

**Checked.** Pod size against node size (0.5 vCPU and 1 GiB pods, 3 per 2-vCPU, 8 GiB node, priced
like an m5.large at $0.096 an hour), the HPA (60% target, 15 s), node provisioning (120 s), image
pull (10 s), Java JIT warm-up on new pods, the cache pattern (cache-aside; product updates
invalidate the key).

**For reviewers.** At the 120 req/s base load the 0.5 vCPU pods already run at about 80% CPU, so
the HPA grows the API from 3 to 5 pods before the spike. Is 0.5 vCPU a fair request for a Java
service like this?

Reviewed by: ______________________ (name, role, date)

## Shared node pool: a greedy neighbour: `kubernetes-shared-pool`

Search (Java, HPA at 30% CPU) and Checkout (Go, HPA at 60%) share four fixed nodes; traffic jumps
from 100 to 450 req/s.

**Checked.** Pod and node sizes (1 vCPU pods, three per 4-vCPU node), both HPAs, the request
split (reads to Search and Elasticsearch, writes to Checkout and PostgreSQL), each scenario's
fix. Search's own work is 8 ms (median; the Elasticsearch query is separate).

**For reviewers.** Every scenario misses the 300 ms p95 and 99% availability objectives, because
of the first seconds of an instant 4.5x spike before any HPA reacts. Should the objectives, or
the spike, be gentler so the fixes show as a pass?

Reviewed by: ______________________ (name, role, date)

## Product catalog on sharded MongoDB: `mongodb-hot-shard`

A Node.js catalog API, Redis cache-aside and a 4-shard MongoDB cluster at 2,800 req/s, 95% reads,
product popularity Zipf s = 1.2.

**Checked.** What limits a shard (CPU: 100 pooled connections, 2 vCPU per member), shard topology
(three-member replica sets; reads go to the primary, MongoDB's default), the cache pattern
(cache-aside; product updates invalidate the key), the API's capacity (4 processes per replica,
so the API is not the bottleneck). The hot shard gets 37% of requests and runs out of CPU while
the others have room. The baseline cache is not bypassed: every read pays a lookup and a
write-back, so the scenario says every read misses.

**For reviewers.** Half of each query's time on CPU (the engine's default `cpuShare`) is an
assumption; is it fair for in-memory catalog reads?

Reviewed by: ______________________ (name, role, date)

## Queueing lab: one service under load: `queueing-lab`

One service with four workers and exponential 10 ms service times: an M/M/4 queue.

**Checked.** The scenarios against Erlang C: at 50% load the mean response is 10.9 ms (the run's
median is 10.1 ms), at 90% it is 29.7 ms (median 26.6 ms); at 110% an unbounded queue times every
client out, and a 200 ms queue timeout keeps 91% succeeding. Auto-sizing is off
(`autoSize: false`), so CPU and memory are not modelled and it behaves like the textbook queue.

**For reviewers.** Does the 110% pair make the case for queue timeouts clearly?

Reviewed by: ______________________ (name, role, date)

## Retry storm with a TTL cache: `retry-storm-ttl-cache`

A catalog API with Redis (TTL-derived hit rate) and PostgreSQL; mobile clients with a 400 ms
timeout and three attempts; a burst from 900 to 2,400 req/s for 15 s.

**Checked.** The deliberate anti-patterns (they are the lesson): aggressive client retries, an API
queue with no wait limit and a database queue that waits 2 s, longer than any client. The cache
pattern, the TTL model. Retries more than double the attempts reaching the API during the burst,
yet success is a little higher with them (85% against 82%): rejections are fast and cheap, and a
later attempt often gets through. What retries cost is load and latency: the p95 of successful
requests is about 670 ms with retries and 385 ms without.

**For reviewers.** The model recovers as soon as the burst ends; retries do not keep it
overloaded afterwards (no metastable failure). Would you expect them to, with these settings?

Reviewed by: ______________________ (name, role, date)

## Serverless API under a burst: `serverless-burst`

API Gateway, a Python Lambda-style function (concurrency limit 100) and a DynamoDB table; 150
req/s with a one-minute spike to 1,500.

**Checked.** How the engine models DynamoDB (capacity units, partitions from capacity, 300 s of
burst credits), the function's concurrency and cold starts, retries at two layers (the client and
the SDK's call to the table).

**Modelling choices.**
- The table is provisioned at 100 RCU against about 53 needed at the base load, and 60 WCU
  against about 46.
- The spike lasts a minute (30 to 90 s of a 100 s run), because a short burst cannot exhaust
  300 s of burst credits. Write credits run out about 46 s into the spike, then writes are
  throttled, and the throttling cascades: retried writes hold function instances longer, so the
  function hits its concurrency limit too.

**For reviewers.** Is 100 a realistic reserved concurrency here? Would you provision the table
with this headroom over the base load, or use on-demand for a spiky API?

Reviewed by: ______________________ (name, role, date)

## Event-driven CQRS with Kafka: `cqrs-kafka-read-model`

A Go command service commits orders to PostgreSQL and publishes them to a 12-partition Kafka topic
keyed by merchant; a Java projector indexes them into Elasticsearch, which a Node.js query service
searches. 1,000 req/s, a quarter of them orders, with a 15 s flash sale at 2,500 req/s in every
scenario.

**Checked.** Request paths (commands only write: PostgreSQL first, then the publish; queries only
read Elasticsearch), the partition key (the merchant, so each merchant's events stay in order),
consumers against partitions (12 and 12; the projector's 32 workers cover them), redelivery (3
deliveries, then the dead-letter count), timeouts (a command waits at most 500 ms in the queue,
1 s for PostgreSQL and 500 ms for Kafka: together the users' 2 s), every search scattered over
Elasticsearch's 3 shards with one replica each.

**Modelling choices.**
- The flash sale is in the baseline, so auto-sizing sizes every part for its peak.
- The hot merchant is Zipf 1.15: its PostgreSQL row lock costs about 2 ms a write, so only the
  partition falls behind.

**For reviewers.** The request path never shows the read model's lag: look at the topic's lag,
event age and dead letters. With the hot merchant, events wait about 25 s (p95) against the 10 s
freshness objective while every request succeeds. The publish after the commit is a dual write;
production would use a transactional outbox, which the engine does not model. A failed delivery
goes back to the end of its partition at once, closer to a retry topic than to a consumer that
retries in place: is that a fair model of "gives up after three deliveries"? Is 48 partitions a
fair "more partitions" reflex for about 250 events a second?

Reviewed by: ______________________ (name, role, date)

## Public API: three clients, one slow dependency: `public-api-slow-dependency`

A Java orders API (4 pods, 32 threads each) behind an ALB for the web and mobile apps and a Kong
gateway for partners, which enforces their plan's 450 req/s. Every new order is scored by a
third-party fraud API through an Envoy egress proxy, then committed to PostgreSQL; reads touch only
PostgreSQL. 1,500 req/s, a quarter of them orders.

**Checked.** Client groups (web 40%: one attempt, 10 s; mobile 35%: two attempts, 10 s, 500 ms
backoff; partners 25%: three attempts, 5 s, 200 ms backoff, the API-consumer defaults), the
timeout chain (1 s per fraud attempt, and Envoy's route timeout is also 1 s, so the proxy does not
hold calls the API has given up on; three attempts plus backoff is 3.3 s, plus the API's 1 s queue
wait, inside every client's timeout), the circuit breaker (64 calls in flight, half the API's
128 threads; the baseline keeps about 46 in flight), failing open (`continueOnFailure` on the
fraud call), the partner quota against the partners' 375 req/s. The design review's one high
finding, "Up to 9 attempts reach Egress proxy per request" (the partners' 3 attempts times the
API's 3), is the multiplication the scenarios are about.

**Modelling choices.**
- Partners have a gateway of their own: a gateway's rate limit is one bucket for all clients, so
  only then does the quota act on the retries of exactly the clients that send them.
- The breaker is 64, not lower: at 32 the baseline's own in-flight calls would trip it.

**For reviewers.** One attempt per fraud call helps much less than intuition says (46% succeed in
the window against 36%): is the Little's-law explanation in the scenario convincing? The breaker
scenario names the partner gateway as the primary bottleneck, because rate limiting counts as
saturation (see [engine gaps](../IMPLEMENTATION_STATUS.md#limits-the-templates-run-into)). Would you fail open on fraud
scoring, or queue unscored orders for review?

Reviewed by: ______________________ (name, role, date)

## Flash sale: one hot row, two queues: `flash-sale-order-flow`

A Java checkout API reserves stock and inserts the order in one PostgreSQL transaction, then
enqueues the payment on SQS; a Go payment worker charges the card and publishes to RabbitMQ, where a
fulfilment worker buys a shipping label from a carrier API. 600 req/s with a 20 s sale at 2,400;
15% of requests are orders.

**Checked.** Request paths (orders: the stock row and the order in PostgreSQL, then the enqueue;
product pages: PostgreSQL reads, half of them on the replica), the stock key (the SKU: every order
of a SKU updates the same row, which `rowLocks` models), the payment worker's retries (3 attempts
of 5 s with 500 ms backoff: 16.5 s in the worst case, inside SQS's 30 s visibility timeout; the
charge carries an idempotency key, so retrying it is safe), RabbitMQ's memory watermark (40% of
0.25 GiB at 64 KB a message: about 1,640 messages), the carrier call (2 attempts of 5 s), every
consumer of both queues actually consuming (SQS and RabbitMQ are one shared queue each).

**Modelling choices.**
- Both queues have their presets' partitions (SQS 10,000, RabbitMQ 1,000), so no consumer sits
  idle.
- The chaos scenario is a network-latency fault (+3 s each way) on the carrier link: every label
  call times out, fulfilment drains a few messages a second, and the payment workers stay blocked
  in a publish for longer than SQS's visibility timeout.
- Orders are 15% of requests and the deal is Zipf 1.6, so the hot row is clearly over its capacity
  at the sale's peak rather than borderline.

**For reviewers.** Do your AMQP publishers block while a broker raises a memory alarm, as modelled
here, or time out? Is 0.25 GiB with a 40% watermark a fair small broker? Would you shorten the
locked transaction, as the fix here does, or reserve stock through a queue?

Reviewed by: ______________________ (name, role, date)

## Social feed: a celebrity hot key: `social-feed-hot-key`

A Go feed API reads each author's recent posts from a six-shard Redis Cluster (cache-aside, TTL
model) and Cassandra on a miss; likes and replies update Cassandra and invalidate the cached list.
Mobile (70%, one retry) and web (30%) clients, 2,000 req/s over a million authors.

**Checked.** The cache pattern (cache-aside: Cassandra is linked with `readsOnMiss`, the 20 ms
lookup carries on if it fails, writes go to Cassandra first and then invalidate), Redis executing
commands on one thread per shard however many vCPUs a node has (the cache is auto-sized; the
Memcached scenario gives each node 4 vCPUs for its 4 threads), keys hashing to shards in both
Redis and Cassandra, client timeouts (mobile 5 s with one retry, web 8 s), the Feed API's CPU (set
to 4 vCPU per pod so the celebrity spike does not run out of CPU the auto-sizer would give it for
the baseline).

**Modelling choices.**
- Fan-out on write is not modelled: one message cannot become a write per follower, so the feed
  reads each author's posts on demand.
- Redis commands take 0.4 ms (64 KB lists), so one shard does about 2,500 commands a second and
  the hot key is decisively over it.

**For reviewers.** A cache's metrics are not split by shard, so in the celebrity scenario the
cache averages its hot shard with five quiet ones (about 24% busy); the hot shard shows through
its refused lookups and Cassandra's hot-shard finding (78% of its requests on one shard). Is
0.4 ms per command fair for 64 KB values? Is Zipf 1.5 with a 3.5× spike a fair "celebrity
posts"?

Reviewed by: ______________________ (name, role, date)

## Right-size a catalog API: `right-size-catalog-api`

A Node.js catalog API on three 2 vCPU VMs and PostgreSQL on 2 vCPU and 8 GiB, at 1,800 req/s (90%
reads). The six scenarios are sizing options for Results → Compare → Cost vs. speed and the
Breaking point tab, not incidents; this template has no chaos scenario on purpose, so the map
compares like with like.

**Checked.** The API's event loops (2 processes on 2 vCPU per VM; non-blocking calls), the
database's connection pool (8, the most the validator accepts for 2 vCPU without a warning:
PostgreSQL peaks at a few active connections per core), the buffer cache (a 10 GiB hot working set
against 75% of 8 GiB: 60% of reads from memory), the sizes (CPU set on the API and CPU and memory
on the database, so the options do not depend on auto-sizing; the API's memory is auto), the
prices (each option snaps to an AWS type: c6g.large API VMs, db.m6g.large, db.r6g.large and
db.m6g.xlarge).

**Modelling choices.**
- The clients' network is 1 ms, so the servers' own time shows; the description says so.
- The load is 1,800 req/s, where the database is near its knee, so the options differ.

**For reviewers.** Is a 2 vCPU database at 93% CPU for 1,800 simple catalog queries a second
plausible (a query takes about 2.1 ms on average, half of it on CPU)? Should the map's options
include a Redis cache in front, which would need a cache part in every option?

Reviewed by: ______________________ (name, role, date)

## Video streaming: CDN, origin shield and object storage: `cdn-video-streaming`

Video on demand for a mobile app (45%) and web and smart-TV players (55%) at 1,500 segment requests
a second. Anycast routing spreads viewers over three read-through CDN POPs; their misses go to one
Varnish origin shield, its misses to a Go packager that reads source fragments from S3. Hit rates
come from a one-day TTL over 100,000 segment files (Zipf 1.2), so the caches start empty and warm
up.

**Checked.** Request path (reads only: viewers never write; POP `miss` port to the shield, the
shield's `miss` port to the packager, the packager's GET to S3), the cache pattern (CDN and Varnish
are the only caches and both read through, as the checklist allows; no cache-aside links), every
cache on `ttl_keyspace` with populate on miss, the timeouts (players 8 s and 10 s per attempt; a
POP gives the shield 3 s, two attempts with 100 ms backoff, 6.1 s in all; the shield gives the
packager 2.5 s; the packager waits at most 500 ms in its queue and gives S3 two attempts of 900 ms:
2.35 s), retries only on segment GETs (idempotent), the anycast router (random spread, no
per-request overhead, priced at 0 because it is DNS, not a machine), sizes (the shield auto-sizes
to x2gd.4xlarge, 16 vCPU and 256 GiB, for 100,000 segments of 1.5 MB; the packager is 2 pods of
1 vCPU, about 320 segments a second, against about 120 a second in the baseline; S3's 5,500 GET/s
per prefix is never reached).

**Modelling choices.**
- Three POPs sit behind anycast routing. Behind a single edge with the shield's TTL, every edge
  miss would also be a shield miss; with three, the shield collapses the POPs' misses for the
  same segment and serves about 31% of them.
- The keyspace is 100,000 files at Zipf 1.2: a run is too short to warm a catalogue at a gentler
  skew.
- The packager's CPU is set, so the drawn origin does not depend on auto-sizing. In the short-TTL
  scenario it is asked for about 1,700 segments a second against the 320 it can package: the
  failures are the drawn packager's, sized for video on demand.
- The cold start is its own 20 s run measured from the first request; inside the baseline's
  warm-up it would not show.

**For reviewers.** The POPs are priced at the CDN preset's illustrative hourly rate; a real CDN
bills per GB and per request, and at 1,500 segments of about 1.5 MB a second data transfer would
dwarf every line in the cost (the template description says it is left out). The engine has no
request collapsing, so concurrent misses for one segment all travel to the origin; a real POP and
Varnish collapse them, which matters most in the first second of a cold start. A player's retry
goes through anycast routing again and can land on another POP (the engine picks one at random);
real anycast keeps a viewer on one POP, so the outage's 92% may be a few points optimistic. Is one
shield node a fair "as drawn", and is Zipf 1.2 over 100,000 files a fair stand-in for titles times
segments?

Reviewed by: ______________________ (name, role, date)

## Marketplace search on OpenSearch: `search-opensearch-catalog`

Shoppers search a marketplace from a web shop (60%) and a mobile app (40%); sellers edit listings
from the same apps (5% of requests). A Go search API reads a Redis query cache (cache-aside, 40%
hits) and otherwise searches OpenSearch: 3 primary shards of 30 GiB, one replica each, six 8-vCPU
nodes. Edits go through a Listings API onto a Kafka topic keyed by listing; a Java indexer writes
them to OpenSearch. 1,400 req/s.

**Checked.** Request paths (searches: the cache lookup, then OpenSearch on a miss; edits: the
publish only, then the indexer's write; the load balancer sends each type only to its own API),
the cache pattern (cache-aside: the OpenSearch link has `readsOnMiss` and order 0, the cache link
order 1 with a 50 ms timeout and `continueOnFailure`; results are not invalidated on an edit, they
age out, which is what query caches do), every search scattered to all shards with the
coordinating node's merge (`routerOverheadMs` 2 ms, set by hand, see the
[engine gaps](../IMPLEMENTATION_STATUS.md#limits-the-templates-run-into)), index writes waiting for the replica
(OpenSearch's default) and replayed at full cost (`replicaApplyFactor` 1.0: document replication
indexes the document again on the replica), the thread pools (21 per node: 13 search threads for
8 vCPU, (8 × 3 / 2) + 1, plus 8 write threads), the timeouts (the API gives OpenSearch 1 s with no
retry and waits at most 500 ms in its own queue, inside the web shop's 10 s and the mobile app's
8 s with one retry; the indexer makes three attempts of 2 s with 200 ms and 400 ms backoff, safe
because each write carries the listing's version), Kafka (12 partitions, 12 consumers, keyed by
listing so one listing's edits stay in order), sizes (OpenSearch CPU set to 8 vCPU per node,
memory auto: 16 GiB, priced as c6g.2xlarge; the APIs and indexer are pods with CPU set; Redis
cache.m6g.large and Kafka 3 × kafka.m7g.large auto-sized).

**Modelling choices.**
- The query cache has a fixed 40% hit ratio, not the TTL model. With the TTL model the cold start
  sent every search to OpenSearch, and the oversharded cluster never recovered: the cache fills
  only from successful searches, and a search fails when any of its shards turns it away. A fixed
  ratio compares steady states.
- The search API is non-blocking, as a Go service is, with 2 GiB per pod.
- The search queues are 200 per node, not OpenSearch's default 1,000. With 1,000, the slowdown
  recovers about 7 s after the fault instead of 2 s, and 78.8% of requests succeed over the run
  instead of 81.9%: long queues keep running searches the API has already given up on.
- The oversharded scenario keeps the CPU: the engine runs each shard copy as an instance, so
  12 shards × 2 copies get 2 vCPU each. It also gives each copy 16 GiB, as much as a whole drawn
  node, so that option has four times the memory and is priced higher (24 r6g.large against
  6 c6g.2xlarge).
- No hot working set is set, so the buffer cache is not modelled.

**For reviewers.** Every client group sends the same read/write mix, which is why the writers are
sellers using the shoppers' apps. The engine has one pool per OpenSearch node for searches and
index writes, and a write holds its slot while it waits for the replica; OpenSearch has separate
search and write pools, so index writes here interfere with searches a little more than in a real
cluster. A search fails here if any shard copy turns it away; OpenSearch returns partial results by
default (`allow_partial_search_results`), so some of the peak's and the slowdown's failures would be
incomplete result pages instead. Is a 4.5 ms median for a 7.5 GiB shard against 13 ms for a 30 GiB
one a fair split between per-shard overhead and per-document work? Would you shorten the search
queue as this template does?

Reviewed by: ______________________ (name, role, date)

## .NET SaaS on SQL Server: readers blocked by writers: `sqlserver-saas-blocking`

A multi-tenant accounting app: browser users and customers' integrations call an ASP.NET Core API
(four instances, 64 synchronous threads each) that keeps every tenant in one SQL Server database
(16 vCPU, 8 cores of two hyperthreads each, and 32 sessions). 1,500 req/s over 2,000 tenants, 15%
of them postings; each posting updates its tenant's totals row, and the tenant's screens read it.

**Checked.** Request paths (reads and postings both go to the one database, nothing else is on the
path), the lock key (the tenant: a posting's transaction updates the tenant's totals row, so
`rowLocks` queues a tenant's postings behind each other and, with locking reads,
`readsWaitForWrites` makes that tenant's reads wait for them; both are SQL Server's defaults in the
engine), the session pool (32, four per physical core; the design review's "fewer connections
than callers", 256 API threads against 32 sessions, is the narrow point the month-end scenarios
are about), client groups (browsers 75%: one attempt, 15 s; integrations 25%: three attempts,
15 s, 1 s backoff, POSTs with an idempotency key), the timeout chain (the API queues a request at
most 2 s and waits 3 s for SQL Server, which queues a query at most 2 s for a session; the load
balancer gives up after 10 s, inside the clients' 15 s), the API's CPU (set to 4 vCPU per
instance, 2 cores of two hyperthreads each, 45% busy). On AWS: the API on 4 × c6i.xlarge and the
database priced as a c6i.4xlarge; the template names the x86 families (c6i, m6i, r6i) so nothing
snaps to Graviton, which SQL Server and Windows do not run on.

**Modelling choices.**
- The database's 16 vCPU count as 8 cores of two hyperthreads
  ([ADR-0091](adr/0091-count-a-vcpu-as-a-hyperthread-unless-the-design-or-its-instance-family-says-otherwise.md));
  it is 14% busy on a normal day.
- Month-end keeps the normal mix of postings and only concentrates traffic on the largest
  tenants (Zipf 1.2) and lengthens postings (median 6 ms, p95 60 ms), so the readers are what
  tips it over.
- The posting tail (p95 60 ms) gives many medium waits. A heavier tail made the results hinge on
  single long postings; with this one the direction holds across seeds (below).

**For reviewers.** The price snapshot has no RDS for SQL Server types, so the database is priced as
a self-managed c6i.4xlarge without a licence, $497 a month. A licence-included 16 vCPU instance
costs several times more; the description says the cost leaves out the licence.
Month-end depends on the few longest postings: on seeds 12 and 13 it succeeds 86.9% and 89.9%,
with RCSI 100% and 99.0%, and append-only 100% (p95 87 ms on both). RCSI's p95 is 292 and 529 ms
there (608 ms on the template's seed), so RCSI alone misses the 250 ms objective on all three, and
which part is named the bottleneck when the waiting postings fill the sessions, the database or
the API behind it, depends on the seed; the direction does not.
Append-only postings are modelled by turning row locks off: is that a fair stand-in for inserts
plus a rollup job whose cost, and the totals' delay, are not modelled? Is synchronous data access
(a thread per request) fair for a .NET SaaS today? With async calls the threads would be released
and the wait would move into the connection pool, which the database's session queue already
models. In the failover no part is saturated although 18% of requests fail: a planned outage is
not counted as overload, and the fault-impact finding carries it. No standby is drawn; the outage
stands in for an availability-group or Multi-AZ failover. Would you add EF Core's retrying
execution strategy? Here only the integrations retry.

Reviewed by: ______________________ (name, role, date)

## User profiles on MySQL: replica lag and stale reads: `mysql-replica-lag`

A Go profile API for a mobile app and a web app reads from three MySQL 8 replicas and writes to the
primary; each replica applies the primary's changes on 4 worker threads. 1,500 req/s over 200,000
users, 10% of them updates; a settings surge takes updates to 1,050 a second.

**Checked.** Request paths (reads go to the replicas, `readFrom: replicas`; updates go to the
primary and are replayed asynchronously), replay (4 applier threads per replica,
replica_parallel_workers' default since MySQL 8.0.27, at 70% of the write's execution time: about
890 writes a second per replica), what counts as stale (a replica read of a user whose latest
committed change that replica has not applied; changes become visible in commit order, as with
replica_preserve_commit_order), client groups (mobile 65%: two attempts, 10 s, 500 ms backoff, safe
because the settings update is an idempotent PUT; web 35%: one attempt, 15 s), timeouts (the API
queues a request at most 1 s and waits 1.5 s for MySQL, which queues a query at most 1 s; the load
balancer gives up after 5 s), sizes (four MySQL instances of 4 vCPU with 16 connections each, the
most the validator accepts, a third of each query's time on CPU, priced as db.t4g.xlarge; the API
on 4 × c6g.large), the surge (2,400 req/s at 56.25% reads keeps reads at 1,350 a second and
changes only the writes, inside the run budget).

**Modelling choices.**
- Writes take a median of 5 ms (the profile row, its history row and a search row) and replay at
  70% of that. At the engine's default 50%, 4 workers would apply about 1,250 writes a second,
  more than the surge, and lag would need write rates beyond the run budget.
- No scenario waits for every replica (`replication: all`; the closest MySQL setting is Group
  Replication's consistency AFTER). The setting MySQL users reach for, semi-synchronous
  replication, waits for a replica to receive a change, not to apply it: it does not prevent stale
  reads, and the engine cannot model it.

**For reviewers.** Is 70% of the write's time a fair cost for applying a row-based change on a
MySQL 8 replica (every index is still updated; parsing, planning and the client round trip are
saved)? Stale reads count any reader of a profile with an unapplied change: the engine cannot tell
whether the reader is the user who just wrote (read-your-writes), and it cannot send only those
reads to the primary or wait for the change's GTID (WAIT_FOR_EXECUTED_GTID_SET), the usual fix;
"reads from the primary" is the blunt version. Reads and updates share one key popularity (Zipf
0.7), so the most popular profile is also the most updated (about 8 updates a second in the
surge). There is no cache: a cache-aside Redis would take most reads off the replicas, but a stale
replica read would then stay cached until its TTL or the next write, which the engine does not
model. In "reads from the primary" the bottleneck finding says 25% of the database's 64
connections were busy: the average includes the three replicas, which serve no reads, while the
primary's 16 were full and its CPU could do about 2,563 req/s against the 2,516 it received. Is a
5× slowdown a fair picture of an EBS volume out of I/O credits?

Reviewed by: ______________________ (name, role, date)

## Notifications: one campaign, three providers' quotas: `notification-fanout-quotas`

Internal services post notifications to a Go API that puts one SQS message per channel on its own
queue; a sender deployment per channel calls a push gateway (1,000/s), an e-mail provider (50/s)
and an SMS provider (30/s). 12 notifications a second, with a marketing campaign of about 3,100 in
8 s (20–28 s) in every scenario.

**Checked.** Request paths (every notification is queued for push, then e-mail; the quarter that is
the write type, the recipients who opted in to SMS, is also queued for SMS; each queue's consumers
call only their sender and each sender only its provider, so a failure on one channel never
re-sends another), consumers against workers (push 32 = 4 pods x 8, e-mail 10 = 2 x 5, SMS 12 =
3 x 4; the SQS queues have the preset's 10,000 partitions, so no consumer is idle), pacing (an
e-mail send takes about 185 ms, so 10 workers make about 50 calls a second; an SMS about 450 ms, so
12 workers make about 26 a second), retries (callers: 3 attempts with an idempotency key on the
request; senders: 3 attempts with 200 ms backoff, and the e-mail and SMS calls carry an idempotency
key; SQS gives up after 5 receives and dead-letters), timeouts (callers 5 s against the API's
0.5 s queue wait plus three 1 s publishes; a sender's worst case is 6.6 s for e-mail and 9.6 s for
SMS, 27 s in the backoff scenario, all inside SQS's 30 s visibility timeout), sizes (auto-sized;
the campaign is in the baseline workload, so every part is sized for it). The design review's
three high findings, "Up to 9 attempts reach" each provider per request, multiply the callers' 3
attempts by the senders' 3; a caller retries only when the API fails, possibly after it has
queued, which is why the request carries an idempotency key.

**Modelling choices.**
- Push has 32 workers, so the campaign's pushes go out within about a second (p95 age), the
  contrast with e-mail the template needs.
- E-mail has 10 workers on two pods of 5, which fill the 50/s quota. The engine spreads a
  queue's deliveries round-robin over the consumer service's pods, so pods with uneven worker
  counts would send less.
- The backoff scenario's base is 0.8 s, so one delivery takes at most 27 s, inside the 30 s
  visibility timeout.
- Each channel has its own queue. With one queue whose consumer called push, e-mail and SMS in
  turn, a 429 from the SMS provider would redeliver the whole message and send its push and e-mail
  again (the engine redelivers a message whole, as SQS does).

**For reviewers.** The API has no database: a production notification service would check
preferences and record what it sent; left out to keep the channels in focus. Pacing is by worker
count, because the engine has no rate limit on a queue's consumers; production senders would use a
token bucket at about 90% of the quota. A failed message goes to the back of the queue at once,
where SQS would hide it until its visibility timeout ran out: is that a fair model of "gives up
after five receives"? Provider cost is metered on every call, including 429s and calls refused
during the outage, so the 40-worker and SMS-outage scenarios overstate the bill.

Reviewed by: ______________________ (name, role, date)

## Live match telemetry on NATS: drop or buffer: `nats-live-telemetry`

Game servers post match events through a load balancer to a Go ingest gateway, which publishes them
to NATS; a queue group of 16 Go aggregators appends each event to the match history in DynamoDB
and then updates a Redis leaderboard. 1,000 events a second, all writes, on core NATS
(at-most-once, a 2,000-event pending limit); one scenario switches to JetStream.

**Checked.** Request paths (writes only; the aggregator writes the match history first, a put keyed
by event id, and bumps the score last, so a failed history write never moves the leaderboard and a
JetStream redelivery repeats only the idempotent put), Redis as the leaderboard's store rather than
a cache (it gets only writes, so the cache-aside rule does not apply; one command thread at
0.05 ms a command, about 5% busy), consumers against pods (16 subscribers on 3 x 16 workers, 32 on
6 x 16; 1,000 partitions as in the preset, so none is idle), core NATS settings
(`delivery: at_most_once`, one delivery, no ack wait) against JetStream's (at least once, a
million-event stream, acks after the three replicas, 5 deliveries, a 30 s ack wait), timeouts
(game servers 1 s with one retry, safe because events carry an id; the gateway's 250 ms queue wait
plus a 250 ms publish timeout fit inside it; the history write's three 200 ms attempts plus 150 ms
of backoff fit far inside the ack wait), DynamoDB on demand (8 partitions, keys are match ids
spread evenly, at most 2,500 writes a second against 4,000), sizes (CPU is set on the gateway,
1 vCPU, and the aggregators, 2 vCPU, because auto-sizing would size them for 1,000 events a second
and the final exists only in two scenarios; the NATS brokers set only CPU).

**Modelling choices.**
- The pending limit is 2,000 events. In the bad deploy core NATS drops about 14,700 events, and
  what gets through is at most about 4.5 s old (p95), against about 15 s on JetStream: the
  trade-off the template is about. At 10,000 it drops about 6,700 but delivers the rest as late as
  JetStream.
- There is no store-outage scenario: on JetStream the engine redelivers a failed event at once, so
  the 5 deliveries are spent within milliseconds unless the aggregator holds the event with long
  retries, which the notification template already shows.

**For reviewers.** Core NATS has no shared backlog: each subscriber's client buffers its own
pending messages, and the server cuts a slow consumer off when its outbound buffer passes
`max_pending`. The template models both as one 2,000-event limit for the queue group; is that
fair? In the two loss scenarios no part is saturated, the fault finding says the system
"absorbed" the slowdown and the queue's lag finding is informational, while half the events are
dropped; the queue's `dropped` counter shows them, and the run's availability counts each one as
a failed request. The design review's "Match history (DynamoDB) has no replica" does not apply to
a managed table that keeps three copies itself. JetStream costs the same as core NATS here because
stream storage is not priced.

Reviewed by: ______________________ (name, role, date)

## API auth: token introspection vs local JWT checks: `auth-token-introspection`

A Go accounts API behind a Kong gateway checks every OAuth token with a rate-limited identity
provider (200 calls/s) and caches the answer in Redis for 60 s; writes that move money always check
again (step-up). Mobile, web and partner client groups; traffic ramps from 150 to 1,350 req/s over
150 s, 4% writes.

**Checked.** Request paths (a read: the token cache, the identity provider only on a miss over the
`readsOnMiss` link, then PostgreSQL; a write: the identity provider first, always, because writes
on a `readsOnMiss` link are always sent, then PostgreSQL; the cache link carries reads only, since
a write does not change what a token check answers), the cache pattern (cache-aside, a 50 ms
lookup that carries on if Redis fails, the TTL model keyed by token over 5,000 active tokens with
Zipf 0.6, a refused introspection not written back), timeouts (the API's 500 ms queue wait, 1 s
introspection, 50 ms lookup and 1 s query come to about 2.6 s, inside the gateway's 4 s, which is
inside the partners' 5 s and the apps' 10 s), retries (only the clients retry: mobile twice,
partners three times; money-moving writes carry an idempotency key; the API does not retry an
introspection), the quota against the baseline (about 150 calls/s at the peak against 200),
database connections (8 for the auto-sized 4 vCPU, under the validator's 16). On AWS: Kong on
t4g.micro, the API 4 pods of 2 vCPU, Redis cache.t4g.micro, PostgreSQL db.t4g.xlarge.

**Modelling choices.**
- The traffic ramps instead of starting at full rate. The cache starts empty, so at a constant
  rate every token's first check would miss at once and run into the quota during warm-up, a
  cold-start storm that would dominate every chart. From 150 req/s the cache fills under the
  quota.
- 4% writes and Zipf 0.6 put the cached baseline at about three quarters of the quota at the peak,
  enough headroom to tell the drawn design from the fragile ones.
- The TTL is 60 s, shorter than the 150 s run, so entries expire inside it and an outage shows them
  running out.
- A scenario cannot remove a link, so "local JWT checks for reads" keeps the Redis lookup as a
  revocation deny-list check that always answers (fixed hit ratio 1, nothing written back) and the
  identity-provider link carries writes only. The signature check adds about 0.2 ms of CPU per
  request.
- The short TTL is 10 s: it shows the failure clearly, and it is a TTL teams pick to make
  revocation faster.

**For reviewers.** Is 200 introspections a second (the preset) a fair quota for a SaaS identity
provider? Would you re-check every money-moving write with the identity provider, or trust
short-lived tokens plus the deny-list? One request every 4 s per active token at the peak is busy
for an app; the model also draws each request's token independently, so a user's burst of calls
when the app opens is not there. In the outage, writes fail closed: would you rather queue them?
No part is saturated in any scenario, because a provider's 429s are not rejections of one of your
parts; the throttling finding carries the story.

Reviewed by: ______________________ (name, role, date)

## Checkout call chain: deadlines and retries per hop: `microservices-call-chain`

A checkout behind an Envoy ingress across four services with their own stores: a Node.js BFF, Java
orders (PostgreSQL plus a Redis order-history cache), Python pricing (PostgreSQL quotes, reached
through an Envoy sidecar route) and Go inventory (DynamoDB). Web shop and mobile app, 600 req/s,
a quarter of them checkouts; the scenarios hang pricing for 30 s and break one rule at a time.

**Checked.** Request paths (order-history reads: the cache, then PostgreSQL on a miss, never
pricing; checkouts: pricing, inventory, the insert, then the cache invalidation, `order` 0 to 3),
the cache pattern (cache-aside: the database link has `readsOnMiss` and order 2, the cache link
order 3 with a 50 ms timeout and `continueOnFailure`), the deadline budget (orders' worst
checkout is a 500 ms queue wait + 800 ms pricing + 500 ms inventory + 500 ms database + 50 ms
cache = 2.35 s, inside the BFF's 2.5 s, inside the ingress's 3 s route timeout, inside the apps'
5 s and 8 s; pricing's 300 ms queue wait plus its 300 ms quote write fit its 800 ms; inventory's
200 + 200 ms fit 500 ms), retries at one layer (only the mobile app, 2 attempts with 500 ms
backoff and an idempotency key on checkouts: 10.5 s worst case), pools (Tomcat's 200 threads per
orders pod, 8 Python workers per 2 vCPU pricing pod, PostgreSQL pools of 8 on 2 vCPU, the most the
validator accepts without a warning), Envoy's `upstreamTimeoutMs` on both routes (3 s and 800 ms),
the sizes (auto, except pricing's CPU and the two databases). The baseline's design review has no
timeout or retry finding; the retry scenario's three high findings ("Up to 54 attempts reach
Pricing per request") are its story.

**Modelling choices.**
- The circuit breaker sits on the pricing route (an Envoy sidecar) and has a scenario of its own.
  At the ingress it would count every route, so whenever checkouts piled up it would turn
  order-history reads away too.
- The fault is a latency fault on pricing's link, not a slowdown of pricing: a slowdown saturates
  pricing's 32 workers, its own 300 ms queue timeout sheds the excess, and a missing timeout
  upstream then changes little. A hang, the case timeouts exist for, needs pricing to answer late,
  not to refuse.
- Pricing's CPU is set (2 vCPU per pod), so it does not turn requests away on CPU in the fault
  scenarios before the story starts.
- The design review ignores `upstreamTimeoutMs`, so both Envoy links also carry the route timeout
  as a link timeout (the same value); otherwise the baseline's review says "waits indefinitely".
- The wasted-work finding counts only work finished after the *client* gave up, not after an inner
  caller timed out, so the inverted scenario turns the whole budget around (apps shortest) rather
  than one inner pair.
- The apps' timeouts are 8 s (web, one attempt) and 5 s (mobile, two attempts), so the inverted
  scenario separates them: the web shop waits out a 5 s checkout, the app does not.
- The BFF runs one event loop per pod, matching its auto-sized 1 vCPU.

**For reviewers.** Is 800 ms a fair deadline for a quote whose p99 is under 100 ms? Is a hang
(every call 5 s late) the right test for timeouts, rather than errors? Envoy's ingress breaker at
its default 1,024 opens in the retry and inverted scenarios: would you set a tighter one at the
edge, knowing it cannot tell a read from a checkout? The sidecar is drawn and priced as one proxy;
in a mesh it runs in every orders pod. Orders calls pricing and inventory one after the other (the
engine has no parallel fan-out); a real service might do both at once, which shortens the budget.

Reviewed by: ______________________ (name, role, date)

## Image uploads: API Gateway, Lambda, SQS and S3: `serverless-image-pipeline`

A photo app's upload path on managed AWS services: API Gateway, a Node.js Lambda that stores the
original in S3, writes DynamoDB metadata and queues a job on SQS, and a Python resize Lambda behind
the queue (reserved concurrency 300). Mobile (70%) and web clients, 150 req/s with a viral spike to
900 req/s at 20–50 s in every scenario; half the requests are status reads.

**Checked.** Request paths (an upload PUTs the original, puts the item, then sends the job, in that
order; a status read only reads DynamoDB; the worker GETs the original, PUTs the sizes, then marks
the item ready), the timeout chain (the API's worst case, 2.5 s PUT + 300 ms item + 500 ms send +
a cold start, fits API Gateway's 8 s integration timeout, lowered from its 29 s default so it gives
up before the clients' 10 s; the worker's worst case, 5 s GET + 5 s PUT + 500 ms update + the
resize (about 4 s at p99 on 1 vCPU), fits its 60 s function timeout), the visibility timeout (360 s,
six times the function timeout, as AWS advises), redelivery (5 receives, then the dead-letter
queue), retries at one layer per path (the mobile app retries an upload, which its client-generated
photo id makes safe; SQS redelivers a failed job; the SDK calls make one attempt), the queue (one
shared SQS queue, `partitions` 10,000, 300 consumers standing for the event source's maximum
concurrency, equal to the reserved concurrency so the poller is never throttled), Lambda sizes
(1,792 MB is one vCPU, 1 GB about 0.58), DynamoDB on demand (8 partitions, far from their limits).

**Modelling choices.**
- There is no visibility-timeout scenario. Lambda refuses to connect a queue whose visibility
  timeout is below the function timeout, and the engine does not stop a function at its timeout,
  so duplicates from a short visibility timeout cannot be shown honestly for a Lambda consumer
  (`flash-sale-order-flow` shows them for a container worker).
- There are no poison images. Failures in the engine are random per call, never tied to a message,
  and a failed delivery is visible again at once, so an outage dead-letters within seconds where
  SQS would wait a visibility timeout between receives.
- The reserved-concurrency scenario lowers the event source's concurrency with it, as AWS advises.
  With more pollers than instances, throttled deliveries come straight back and are dead-lettered
  within seconds; on AWS they return minutes apart.

**For reviewers.** Is 0.8 s median (2.5 s p95) a fair Pillow resize to three sizes on one vCPU?
Would you keep the SDK's own retries in the worker, where a redelivery repeats the GET and the
resize? In the 512 MB scenario only the resize slows with the CPU (S3 and DynamoDB waits do not),
which is how power tuning usually comes out for this kind of function: fair? Two review findings
do not apply: "Photos API (Lambda) gives up before resize-jobs (SQS) does" (a producer waits only
for the publish) and "Photo metadata (DynamoDB) has no replica". Presigned URLs and S3 event
notifications, the usual production design, cannot be drawn (a client has one link, S3 emits no
events). The story is in the queue's numbers (backlog, job age, jobs left at the end), not the
request path.

Reviewed by: ______________________ (name, role, date)

## RAG assistant: living within the LLM provider's limits: `llm-rag-assistant`

A Node.js chat API embeds each question, looks for an answer to a similar question in a Redis
semantic cache, and only on a miss searches an OpenSearch k-NN vector store and asks a hosted LLM
(30 calls/s, 150 in flight). A web chat and integrations are the client groups; uploads go through
SQS to an ingest worker that embeds and indexes them. 40 questions/s, 5% of requests uploads.

**Checked.** Request paths (a question: the embedding, then the cache lookup, then on a miss both
`readsOnMiss` links in order, the k-NN search and then the completion, and the answer written back;
an upload: only the publish to SQS, and the worker embeds and bulk-indexes, so nothing on the write
path reaches the LLM or the cache), the cache pattern (cache-aside, a 50 ms lookup that carries on
if Redis fails), timeouts (the completion's 20 s × 2 attempts + 1 s backoff, the embedding's
2 × 2 s and the 2 s search come to about 47 s, inside the load balancer's 55 s and both clients'
60 s; the SQS consumer gives up at 45 s, inside the 60 s visibility timeout, and the worker's own
worst case is about 43 s), retries (completions, embeddings and searches change nothing, so
retrying them is safe; the design review's "Up to 4 attempts reach LLM completion API per request"
is the integrations' 2 times the SDK's 2, which the launch scenario shows), the provider's limits
against the baseline (23 calls/s against 30; about 72 in flight against 150, Little's law at about
3.1 s a call), the vector store (three shards with one replica each, every search scattered over
all three; 24 GiB of vectors and graphs, 8 GiB a shard, fit in 16 GiB per node, buffer hit ratio
1.0), SQS partitions (10,000, so all 16 consumers work). On AWS: chat API 3 pods of 2 vCPU, Redis
cache.t4g.medium, OpenSearch 6 × x2gd.medium (self-managed, 1 vCPU and 16 GiB: the cheapest type
with room for the graphs at this load), an ALB.

**Modelling choices.**
- The LLM preset (50 calls/s, 100 in flight, about 2.1 s a call) cannot reach its own rate limit:
  50 calls/s × 2.1 s is about 107 in flight, so its cap binds first. The template has 30 calls/s
  and 150 in flight, so the quota binds on a spike and the cap only when the provider slows down.
- There is no ingestion-burst scenario: the read/write mix is fixed for a run, so a burst of
  uploads alone cannot be scheduled. Ingestion stays in the design as a write path that never
  calls the LLM.
- The vector store sets 16 GiB and leaves CPU on auto: k-NN graphs need the memory.
- Chunks are routed by document id, so upload keys are uniform (skew 0) and no vector-store shard
  is hot.

**For reviewers.** No part is saturated in any scenario, even when a quarter of questions fail in
the window: a provider's 429s and throttles are not rejections of one of your parts, so the
critical throttling finding carries the story; the scenario copy points at it. Is 40% a fair
semantic-cache hit rate for a support assistant? Is 30 calls/s and 150 in flight a fair account
quota (providers state tokens per minute, which the engine cannot count)? Would you let the SDK
retry a 429 in an interactive chat, or fail fast and show "try again"? The embeddings API has one
latency for a question and for a batch of chunks (one distribution per part). The design review's
"Chat API gives up before ingest-jobs (SQS) does" and "5 synchronous hops" count the ingest worker
as part of the upload's request, although the upload is answered once the job is queued. Every
call that reaches the LLM is billed, 429s included, so the launch scenario's cost is overstated.

Reviewed by: ______________________ (name, role, date)
