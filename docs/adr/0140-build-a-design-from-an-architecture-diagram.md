---
status: proposed
date: 2026-12-14
decision-makers: Majid Abarghooei (owner)
---

# 0140. Build a design from an architecture diagram

## Context and Problem Statement

A design can be imported from a docker-compose file, Kubernetes manifests or a Terraform plan
([import.md](../import.md)). Those exist once a system is built, and they rarely say who calls
whom, so the imports suggest links instead of adding them. Early in a design, in an RFC, a team has
a diagram instead: Mermaid in the markdown, C4 in PlantUML, or a drawing in Excalidraw or Miro. A
diagram is the opposite of an infrastructure file: it says who calls whom and almost nothing about
sizes or speeds.

How should ArchSim build a design from a diagram, and from which formats?

## Decision Drivers

- The import report stays the contract: every guess listed with its reason, nothing invented, and
  links the diagram does not state suggested rather than added.
- A text format kept in a repository imports the same way every time.
- Formats without a structure worth parsing are still covered.
- One way of reading a box serves every format.

## Considered Options

- (a) Importers for Mermaid and C4, and an MCP prompt that has an agent build the design from any
  other diagram by the same rules
- (b) The MCP prompt alone, for every format
- (c) Importers for every format, Excalidraw and Miro JSON included

## Decision Outcome

Chosen option: (a), because Mermaid and C4 are text with a structure that states each box's kind
and each arrow's direction, so a parser reads them deterministically, while a drawing's boxes are
free shapes whose meaning is only in their words, which an agent reads better than a parser.

**Two formats.** `mermaid` reads a flowchart (`flowchart`, `graph`, `flowchart-elk`). `c4` reads
C4-PlantUML's macros, which Mermaid's C4 diagrams share, and with it `mermaid` reads those too:
`Person`, `System`, `Container` and `Component`, with their `Db`, `Queue` and `_Ext` forms, and
`Rel` with its directions. Both go wherever the other formats go: `archsim import`,
`POST /import`, the MCP server's `import_design` and the web app's import dialog. A diagram with
more boxes or arrows than a design holds parts or links is refused before it is read further.

**Reading a box.** A box's part type and technology come, in order, from the kind the diagram
draws it as (a person, a cylinder, a C4 `Db` or `Queue`; a store of another kind its words name
overrules the drawing, so a cylinder naming Redis is a cache), from the infrastructure its words
name (C4's technology first, then its label: `Orders DB (PostgreSQL)`, `Redis`, `API Gateway`,
`Stripe`), from words of what is not on the request path (monitoring, logging, CI: ignored), from a
C4 element outside the design, and from the kind its words say. A box nothing names is a service.
A language names a service's technology, never a box's kind. A role beside named infrastructure,
or after a kind's word, makes a service (`Kafka consumer`, `Users service`; `Admin users` are
clients). Each is a guess the report lists with its reason. The words are data, a vocabulary file
the formats share. Groups (subgraphs, boundaries) are not parts.

**Reading an arrow.** An arrow is a call from its tail to its head. A line without an arrowhead, a
two-way arrow, an arrow out of a database and an arrow out of a cache to anything but what fills its
misses are suggestions to confirm, not links. `Rel_Back` is read as the arrow it draws, from its
second element to its first.

**Numbers.** A diagram's words set no number, not even one written on an arrow: sizes, timeouts,
service times and the workload stay at ArchSim's defaults, as after the other imports. The one
exception is ArchSim's own Mermaid export, which reads back as it was written: its shapes give each
part's kind, its captions the technology, replicas, autoscaling range, shards and read replicas,
and its link labels the request types, timeouts and cache misses. Those numbers, a link's
included, are marked assumed, imported from Mermaid, and the import adds no link the export does
not draw.

**The prompt.** The MCP server offers a prompt, `design_from_diagram`, for any diagram: Mermaid,
C4, Excalidraw or Miro JSON, draw.io, a picture of a whiteboard, prose. It has the agent build the
document from the schema and the part types by the same rules, validate and analyse it, and answer
with the design and a report in the import report's shape. The same text is a resource,
`archsim://guides/design-from-diagram`, which the server's instructions name, so an agent finds it
without the user asking for the prompt.

**In steps.** The prompt and the guide came first, then the `mermaid` importer, then the `c4` one.
As each landed, the guide sent its format to `import_design` before anything is built by hand.

### Consequences

- Good, because an RFC's diagram becomes a design, with the links infrastructure files lack, and a
  team can take the sizes from a Terraform plan later.
- Good, because a Mermaid export of ArchSim's goes back into ArchSim.
- Bad, because people label boxes freely: guesses will sometimes be wrong. The report lists each
  one, and the user is meant to check them before a run.
- Bad, because the frozen Python server recorded no prompts, no guide and three import formats. The
  MCP session replay reads the Java's instructions, resources, prompts and `import_design` through
  `DiagramAnswers`, which fails unless each addition is exactly the one listed.

### Confirmation

`DesignFromDiagramTests` holds the prompt, with and without a diagram, and the guide it shares with
the resource; `DiagramAnswersTests` holds the departures the replay reads. `DiagramPartsTests` holds
the reading of a box, `DiagramWordsTests` each technology of the vocabulary against its part type,
`MermaidScannerTests`, `MermaidLabelsTests` and `MermaidTextTests` the flowchart's syntax and its
bounds, `MermaidImportTests` each kind of box, arrow and refusal, the limits among them, and
`MermaidRoundTripTests` imports the Mermaid export of every template and compares its parts, kinds,
technologies, sizes and links, ports, request types and timeouts included. `C4ImportTests` holds
each C4 element and relation, Mermaid's C4 diagrams, arguments, comments, groups and the limits.

## Pros and Cons of the Options

### (b) The prompt alone

- Good, because it is the least code and covers every format.
- Bad, because the same Mermaid file can give two designs, the CLI and the web app get nothing,
  and the result depends on the agent's model.

### (c) Every format parsed

- Good, because no agent is needed.
- Bad, because an Excalidraw or Miro board is shapes and text with no kinds: the parser would
  guess from words alone, as the agent does, with less sense of context, and each tool's format
  changes without notice.

## More Information

- [import.md](../import.md), the import report.
- Structurizr's DSL is the next format worth an importer: it is C4 too, with its own grammar, and
  would read boxes and arrows by the same rules.
