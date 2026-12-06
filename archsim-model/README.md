# archsim-model

The design document in Java: its records, the upgrades from every older schema, its JSON and JSON
Schema, the component types, the price snapshots, and validation. A plain library with no
framework, so the app, the CLI and the MCP server can read and check a design without the
simulator ([ADR-0012](../docs/adr/0012-separate-model-and-engine-modules.md)). The document itself
is described in [schema.md](../docs/schema.md).

```java
ArchitectureDocument design = DesignDocuments.load(json);          // any schema from 1.0 on
LoadedDesign loaded = DesignDocuments.loadWithUpgrades(json);      // and each value the upgrade changed
ValidationResult result = DocumentValidator.standard().validate(design);
ObjectNode written = DesignDocuments.toJson(design);               // the current schema, defaults filled in
ObjectNode schema = DesignDocuments.jsonSchema();                  // what GET /schema/architecture serves
```

`load` throws `DocumentInvalidException` with a `document.version` issue when the document cannot
be upgraded, or one `document.schema` issue per thing wrong with it. `validate` returns every other
issue, errors and warnings, each with a stable code. `loadWithUpgrades` also gives an
`UpgradeChange` per value an upgrade step changed, by part and setting, to show whoever loaded the
design ([ADR-0139](../docs/adr/0139-say-what-upgrading-a-design-changed.md)).

## Packages

Each package uses only those below it in this table; ArchUnit checks it
([ADR-0029](../docs/adr/0029-model-packages-in-layers-checked-by-archunit.md)).

| Package | What | ADR |
| --- | --- | --- |
| `io.archsim.model` | `DesignDocuments`: load, parse, write, normalize, the JSON Schema | |
| `validation` | `DocumentValidator` and its checks, in order: ids, types, links, the call graph, request types, component rules, workload, prices | [0024](../docs/adr/0024-validation-issues-with-stable-codes.md) |
| `scenario` | finding a scenario and applying its overrides | |
| `catalog` | `ComponentCatalog`, which the editor renders (`GET /components`), and `ComponentFacts`, the same facts typed | [0031](../docs/adr/0031-component-catalog-facts-and-presentation.md) |
| `component` | `ComponentSpec`, `ComponentRegistry`, one package per type; `standard` registers ArchSim's eleven | [0026](../docs/adr/0026-component-specs-and-price-snapshots-in-the-model.md) |
| `pricing` | price snapshots, and `WholeCoreFamilies` | [0026](../docs/adr/0026-component-specs-and-price-snapshots-in-the-model.md) |
| `upgrade` | `Upgrades.CHAIN`: one step per schema version, on the JSON; a step that changes a value notes it (`UpgradeChange`) | [0023](../docs/adr/0023-upgrade-chain-on-the-json.md), [0139](../docs/adr/0139-say-what-upgrading-a-design-changed.md) |
| `issue` | `Issue`, `Severity`, `DocumentInvalidException` | [0024](../docs/adr/0024-validation-issues-with-stable-codes.md) |
| `document`, `distribution` | the records of the current schema | [0022](../docs/adr/0022-records-and-a-pydantic-compatible-codec.md) |
| `codec` | `RecordCodec`: records to JSON and back, and their JSON Schema | [0022](../docs/adr/0022-records-and-a-pydantic-compatible-codec.md), [0025](../docs/adr/0025-json-schema-generated-from-the-records.md) |
| `text` | numbers and values written as Python 3.12 writes them, so messages match the recorded ones | [0027](../docs/adr/0027-python-text-conventions-in-one-package.md) |

A new component type starts here: [adding a component type](../docs/extending-components.md). A
schema change bumps `ArchitectureDocument.SCHEMA_VERSION` and adds a step at the end of
`Upgrades.CHAIN` ([CONTRIBUTING](../CONTRIBUTING.md#changing-simulation-semantics)).

## Price snapshots and whole-core families

The shipped price snapshots are in `src/main/resources/io/archsim/model/pricing/snapshots/`. The
build indexes every file in that folder, so adding a snapshot is adding a file
([pricing](../docs/pricing.md#refreshing-snapshots)). Some golden pricing entries and sizing tests
still expect only the two snapshots shipped today, so a new one fails them until they are changed.

`whole-core-families.json`, beside that folder, lists by provider the instance families whose vCPUs
are whole cores rather than hyperthreads, each with the provider's page that says so. The engine
reads it to decide how a part's vCPUs count. `WholeCoreFamiliesTests` fails when a new snapshot
sells a 1-vCPU type of a family that is not listed: read the family's page, and list it only if the
page says its vCPUs are cores.

## Tests

```bash
./gradlew :archsim-model:test
```

`GoldenParityTests` replays every recorded call in the [golden files](../parity/README.md) and
expects the same output or error. The schema has moved on since they were recorded, and so has some
of the catalog's text, so every comparison goes through `SchemaDepartures`, which reads the Java
output as the frozen engine would have written it; the notes the Java gives on upgrading a recorded
design, which the frozen engine never wrote, are taken out by `UpgradeNoteDepartures`. When an
intended change breaks a golden comparison, see [When a parity test
fails](../docs/development.md#when-a-parity-test-fails). The other tests specify each part, with
jqwik properties feeding random and mutated documents. `ArchitectureTests` checks that the model
uses no framework, database or engine class.

The golden-file reader, `io.archsim.parity`, is in this module's test fixtures, for the other
modules' tests ([ADR-0028](../docs/adr/0028-golden-file-reader-as-test-fixtures.md)).
