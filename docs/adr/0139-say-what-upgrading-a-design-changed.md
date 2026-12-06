---
status: proposed
date: 2026-12-06
decision-makers: Majid Abarghooei (owner)
---

# 0139. Say what upgrading a design changed

## Context and Problem Statement

Three steps of the upgrade chain ([ADR-0023](0023-upgrade-chain-on-the-json.md)) change a value
of an older design as it is read:

- to 1.9, a third-party API's `costPerMillionRequests` of 0 is left unset, so the API costs its
  technology preset's price or is left out of the cost
  ([ADR-0081](0081-price-an-unset-api-at-its-preset-or-leave-it-out-of-the-month.md));
- to 1.11, `architecture.siblingSpeed: 1` pins the design's vCPUs to whole cores, which keeps its
  results but for an auto-sized part that sets its own sibling speed
  ([ADR-0091](0091-count-a-vcpu-as-a-hyperthread-unless-the-design-or-its-instance-family-says-otherwise.md));
- to 1.12, a periodic loop's interval under 0.1 s is raised to 0.1 s
  ([ADR-0121](0121-run-a-periodic-loop-at-most-ten-times-a-second.md)).

The chain recorded only "migrated schema 1.11 -> 1.12", and `DesignDocuments.load` dropped even
that. The web app's editor applies the same steps when it opens a design, without a word. A
design's cost or autoscaler can change on import and the person reviewing its results is never
told.

Where should a change made by an upgrade be said, and in what words?

## Decision Drivers

- The person who loads a design learns what loading it changed, by part and setting, where they
  load it: the web app, the API, the CLI or the MCP server.
- A run of an upgraded design says so in its report, which outlives the moment of loading.
- One wording everywhere: the engine's and the web app's steps say the same words.
- The frozen engine's recorded runs and texts still compare.

## Considered Options

- (a) Each step that changes a value notes the change; each place that loads a design shows the
  notes, and a run's report keeps them among its model notes
- (b) The same notes, kept only in the report
- (c) Diff the document before and after the upgrade and describe each changed path

## Decision Outcome

Chosen option: (a), because the person learns of the change where it happens, the report keeps
it for whoever reads the run later, and each step words its change with its reason.

**The model.** An upgrade step is given the document and a consumer it hands an `UpgradeChange` to
for each value it changes: the part (`nodeId`), the scenario (`scenarioId`) when the value is a
scenario's override, the setting, and a sentence that says what changed and why. `Upgraded`
carries them as `changes`, beside its `notes` (one per step, as the frozen engine wrote them).
`DesignDocuments.loadWithUpgrades` gives the design and its changes; `load` still gives the design
alone; `Upgrades.changesOf` gives the changes, or none for a document that cannot be upgraded. The
sentences:

- `mail.costPerMillionRequests: 0 left unset by the upgrade to schema 1.9, which reads an older
  design's 0 as no price set; the API now costs its technology preset's price, or is left out of
  the cost. Set 0 again if it is free.` (not when the provenance says a person stated it)
- `siblingSpeed: set to 1 for the design by the upgrade to schema 1.11, so its vCPUs stay whole
  cores, as before; clear it to count them as hyperthread pairs, the default from 1.11.`
- `api.scaleIntervalS: 0.05 s raised to 0.1 s by the upgrade to schema 1.12, the shortest interval
  a periodic loop may have.` A scenario's override reads `api.scaleIntervalS in scenario spike: ...`.

**The rule.** The changes go with every answer about the design as it was given, valid or not; a
refusal (an HTTP error, a tool error) says only why it refused. The CLI prints them on standard
error as it reads the design, before anything else it says there, so standard output stays what it
was. Answers derived from a design rather than about it, an analysis, an export, a comparison or a
sweep, keep their shapes: a client checks a design with `/validate` or `validate_design` first,
and each run of it says so in its report. The CLI's commands are the exception, for standard error
costs their output nothing.

**Where they show.**

- A run's report: one model note per change, after the other model notes
  (`assumptions.modelNotes`), whether the run is simulated whole or answered from a sample. The API
  stores a run's design upgraded, so the worker could no longer tell: the API keeps the changes
  with the queued run (`simulation_runs.upgrades`, migration V5) and the worker hands them to the
  simulator (`RunRequest.withUpgrades`). A rerun simulates the design its run stored, already
  upgraded, so it has none.
- The API: a project created, imported or saved from an older design answers with `upgrades`; so
  does `POST /validate`. The field is left out when the upgrade changed nothing, so current designs
  answer as before.
- The CLI: `validate`, `run`, `analyze`, `check`, `compare`, `export` and `calibrate` print
  `note: <sentence>` per change.
- The MCP server: `validate_design` and `simulate` answer with `upgrades`.
- The web app: opening a project, importing a file into a project and importing a file on the
  projects page each show the changes in a notice that stays until dismissed. Its editor's steps
  return the same changes; `upgrade-cases.json`, which the engine writes, holds the two to the same
  words.

The engine moves to 1.6.9: a report of an upgraded design has notes it did not have.

### Consequences

- Good, because no upgrade changes a design's cost, sizing or autoscaling without saying where.
- Good, because the report of a run of an older design says how it was read, so its results can
  be checked against the design as written.
- Neutral, because an older design shows its notes each time it is opened until it is saved at
  the current schema, and the runs table gains a column.
- Bad, because the frozen engine's recorded designs are at schemas 1.3 to 1.7: every recorded run,
  CLI text and MCP answer of one now has the notes its upgrade gives, which the frozen engine never
  wrote. `UpgradeNoteDepartures` takes out exactly those notes before comparing, and fails a report
  or an answer without all of them in order. A command's standard error is not held so, for a
  command may refuse before it reads the design; the CLI's tests hold each command to printing them.

### Confirmation

`UpgradeChangesTests` holds each step's changes: one per API price left unset, none for a stated
price; one for a design pinned to whole cores, none when it sets its own; one per interval raised,
in a part and in a scenario, none for those left as written. `UpgradedRunTests` holds a run's
notes, whole, answered from a sample, and given by its request. `RunPreparationTests`,
`RunsTests`, `RunClaimsTests`, `ClaimedRunTests` and `WorkerSimulationTests` hold a queued run's
changes from preparation to the worker's report. `ProjectUpgradesTests` and `AnalysisServiceTests`
hold `upgrades` on a project and on `/validate`, and the black-box `UpgradesTests` the HTTP
contract; `UpgradeLinesTests` holds every CLI command that reads a design to printing the changes
first, and `McpUpgradesTests` the MCP server's answers. In the web app, `upgrade-cases.test.ts`
holds the editor's steps to `upgrade-cases.json`, word for word, and the store's, the import
actions' and the notice's tests show the changes. `GoldenRunsTests`, `SimulationCasesTests`, the
CLI's replays and the MCP session compare the recorded runs through `UpgradeNoteDepartures`, which
`UpgradeNoteDeparturesTests` holds.

## Pros and Cons of the Options

### (b) Only in the report

- Good, because one place changes.
- Bad, because an import or a save that changed a design's cost says nothing until a run, and a
  design that is never run is never explained.

### (c) Diff the document

- Good, because a future step is noted without being written to.
- Bad, because a diff says what changed but not why, and it would note a step's harmless
  rewrites, such as a default written out, as changes.

## More Information

- [ADR-0023](0023-upgrade-chain-on-the-json.md), the upgrade chain.
- [docs/schema.md](../schema.md#versioning-and-migrations), the steps that change a value.
