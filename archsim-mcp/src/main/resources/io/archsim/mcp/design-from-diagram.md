# Build an ArchSim design from an architecture diagram

A diagram says who calls whom. It rarely says how big anything is or how fast. Map what the
diagram states, guess only each part's type and technology, leave every number at ArchSim's
defaults, and say what you guessed.

A Mermaid flowchart and a C4 diagram (C4-PlantUML or Mermaid C4), alone or in markdown such as an
RFC, have importers: call `import_design` with `format: "mermaid"` or `"c4"`, check each guess in
its report against the diagram, confirm or drop the links it suggests, and go on from step 7.
Build any other diagram by these steps.

## Steps

1. Read the document's schema (`archsim://schema/architecture`) and the part types
   (`list_part_types`). A template like the diagram (`list_templates`, `get_template`) shows a
   whole document.
2. Make one part per box on the request path. Keep the box's text as the label.

   | The box is | Part type |
   | --- | --- |
   | users, a browser, a mobile app, a partner calling the API | `traffic_source`, `web_client`, `mobile_app` or `api_consumer` |
   | a load balancer, API gateway, ingress or reverse proxy | `load_balancer` |
   | a service, API, worker or function (a function: `platform: "serverless"`) | `service` |
   | a database, data store or search index | `database` |
   | a cache or CDN | `cache` |
   | a queue, topic, stream or event bus | `message_queue` |
   | a system outside the design: payments, email, identity, an LLM API | `external_api` |

   Set `technology` when the box names one (PostgreSQL, Redis, Kafka, Nginx) and
   `list_part_types` lists it for that type.
3. Leave out what is not on the request path: monitoring, logging, CI/CD, people's roles, notes,
   legends. A group (a VPC, a region, a boundary) is not a part.
4. Make one link per arrow, from the part that calls (the arrow's tail) to the part it calls (its
   head). A queue links to its consumers. A cache needs somewhere for its misses: link its `miss`
   port to the database behind it, unless the services that read the cache call that database
   themselves. A line without an arrowhead, a two-way arrow, an arrow out of a database, or an
   arrow out of a cache to anything but the store behind it is not a link: list it as a link to
   confirm.
5. Set no number the diagram does not state. Where it states one (3 replicas, 1,000 requests a
   second, p95 under 200 ms), set it and record it in `provenance` under its path
   (`nodes/<id>/<key>`, `edges/<id>/<key>`, `workload/<field>`) as
   `{"kind": "assumed", "source": "the diagram", "note": "<what the diagram says>"}`.
6. A design needs clients. When no box is one, add a `traffic_source` that sends to the entry
   point (a load balancer, else the service nothing calls), and list it as a guess.
7. Call `validate_design` and fix every error, then `analyze_design`.

## Answer with

- the design document, written to a file when you can;
- a report, as ArchSim's importers write one:
  - **mapped**: what the diagram states, box by box;
  - **guessed**: each part's type and technology, and why;
  - **ignored**: the boxes and lines left out, and why;
  - **links to confirm**: `source -> target`, and why;
  - **issues**: what `validate_design` still reports.

Say that sizes, service times and the load are ArchSim's illustrative defaults until they are
measured (`calibrate`), and offer to simulate. A run of this design is an estimate to test, not a
measurement.
