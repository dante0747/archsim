# archsim-tools

The repository's own tooling: the commit message check, CI's changed parts, the release check and
the price refresh ([ADR-0072](../docs/adr/0072-move-the-repositorys-tooling-to-java-and-retire-the-cpython-recorders.md)).
The first three use the JDK alone, so Java's source launcher (Java 22 or later) runs them from
source without a build.

## The commit message check

Every commit message must be a [Conventional Commit](https://www.conventionalcommits.org) with no AI
co-author trailer ([CONTRIBUTING](../CONTRIBUTING.md#pull-requests)).

```bash
java archsim-tools/src/main/java/io/archsim/tools/commits/CheckCommits.java --file .git/COMMIT_EDITMSG
java archsim-tools/src/main/java/io/archsim/tools/commits/CheckCommits.java --range origin/main..HEAD
```

The `commit-msg` hook (`.githooks/commit-msg`, enabled by `make hooks`) runs the first with
`$JAVA_HOME`'s Java when it is set, else `java`. CI's `commits` job runs the second on every
commit a pull request or push adds. A `fixup!` or `squash!` commit passes locally, before it is
pushed.

## CI's changed parts

CI's `changes` job works out which jobs a change can affect and skips the rest
([development](../docs/development.md#ci)).

```bash
java archsim-tools/src/main/java/io/archsim/tools/changes/ChangedParts.java --base BASE_SHA --head HEAD_SHA
```

The paths and the jobs they need are in `Rules`; the first rule that covers a path decides, and a
path no rule names runs every job. A change to anything the website is built from (`apps/web/`,
`docs/`, `examples/`, the README, the changelog, `NOTICE`), or one that deletes any file, runs the
website's checks, since the docs may link to it.

## The release check

The release workflow runs this before it publishes images
([ADR-0077](../docs/adr/0077-publish-release-images-to-ghcr-and-run-them-from-compose.md)). It
checks that the tag names the version in `gradle.properties`, and that `docker-compose.yml` and
`deploy/compose.yaml` run both images at that version from the workflow's registry.

```bash
java archsim-tools/src/main/java/io/archsim/tools/release/CheckRelease.java --tag v1.0.0 --registry ghcr.io/dante0747
```

## The price refresh

Writes a snapshot of a provider's public list prices among the ones archsim-model ships, and
summarises what changed since the last ([pricing](../docs/pricing.md#refreshing-snapshots)).
ArchSim never calls a price API at runtime.

```bash
./gradlew :archsim-tools:run --args="prices aws --region us-east-1"
./gradlew :archsim-tools:run --args="prices azure --region eastus"
GOOGLE_API_KEY=... ./gradlew :archsim-tools:run --args="prices gcp --region us-central1"
./gradlew :archsim-tools:run --args="prices diff archsim-model/src/main/resources/io/archsim/model/pricing/snapshots/NEW.json"
```

A snapshot keeps a stable text format (keys, number formats and order), so the next one diffs
cleanly against the last. `.github/workflows/prices.yml` runs the installed commands:
`./gradlew :archsim-tools:installDist`, then
`archsim-tools/build/install/archsim-tools/bin/archsim-tools`.

| Classes | What they do |
| --- | --- |
| `PricesCommand`, `AzureCommand`, `GcpCommand`, `DiffCommand` | the commands |
| `AwsPrices`, `Ec2Prices`, `RdsPrices`, `ElastiCachePrices`, `MskPrices`, `UsageRates`, `Burstables` | AWS's offer files, by service |
| `AzurePrices`, `GcpPrices` | Azure's Retail Prices API and GCP's Cloud Billing Catalog API |
| `Snapshot`, `SnapshotWriter`, `SkuList` | one entry per type, shape and price, written in order |
| `HttpDownloads` | the downloads, with a cache of whole files |
| `PriceDiff` | the summary of a snapshot against the newest older one |

## Tests

```bash
./gradlew :archsim-tools:check
```

They run the commit and CI commands through the source launcher, so nothing beyond the JDK creeps
in. The price refresh's output is compared with snapshots and summaries recorded for the same
samples (`src/test/resources/io/archsim/tools/prices/`). `ArchsimCheckActionTests` runs the
archsim-check action's step in bash (Linux only), and `CommitMsgHookTests` runs the hook in `sh`
(skipped where there is none).
