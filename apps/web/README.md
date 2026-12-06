# @archsim/web

The ArchSim editor, and the website [archsim.io](https://archsim.io) as a second, static build of
the same code. Next.js 16 with React Flow, Zustand, Tailwind CSS v4, Radix, Recharts and elkjs.

Start PostgreSQL, the API and a worker as [Run from source](../../docs/getting-started.md#run-from-source)
describes, then:

```bash
npm ci
npm run dev          # http://localhost:3000
npm test             # unit tests (Vitest and Testing Library)
npm run lint
npm run typecheck
npm run build
npm run e2e          # end-to-end tests against the build (Playwright, e2e/)
npm run dev:site     # the website, http://localhost:3001
```

## How it talks to the API

The browser only calls its own origin. `src/app/api/[...path]/route.ts` forwards `/api/v1/*` to
`ARCHSIM_API_URL` (default `http://127.0.0.1:8000`), and so does the API's OAuth resource metadata,
`/.well-known/oauth-protected-resource/**`. `src/lib/api.ts` is the typed client, and
`src/lib/types.ts` holds the API's and the report's types.

Domain rules live in the engine, not here. Auto sizes, cost and the design review come from
`POST /analyze` (`src/store/sizes.ts`), runs are simulated by the workers, and the inspector forms
are generated from the component catalog (`GET /components`), so a new component type needs no
change here. Objective checks, replay events and sweep analysis still have TypeScript copies in
`src/lib/` (`slo.ts`, `sweep.ts`), held to the engine's output by the fixtures below.

## Layout

| Path | What |
| --- | --- |
| `src/app/` | routes: home, `projects/[id]` (the studio), `templates`, `r/[slug]` (share links), `settings`, `signin` |
| `src/store/` | Zustand stores: `editor` (graph, undo, validation), `runs` (queueing and polling runs), `sizes`, `decide`, `seed-groups`, `team`, `auth`, `ui` |
| `src/lib/` | the API client and types, document and graph conversion, connection rules, layout, formatting |
| `src/components/editor/` | the canvas, parts and links, inspector, command palette, top bar |
| `src/components/build/` | Design workspace: technology picker, design review, import, export, calibrate |
| `src/components/stress/`, `timeline/` | Test workspace: faults, the replay timeline |
| `src/components/decide/` | Results workspace: the answer, compare, breaking point, cost |
| `src/components/dashboard/` | Dashboard workspace: Grafana-style panels |
| `src/components/explain/`, `results/`, `report-view/` | calculations, traces and report panels |
| `src/components/team/`, `share/`, `auth/`, `projects/`, `templates/` | review, share links, sign-in, the project and template lists |
| `src/components/agent/` | WebMCP tools for agents in the browser ([agents](../../docs/agents.md)) |
| `src/components/ui/` | shared primitives: buttons, inputs, overlays, badges |
| `*.site.tsx`, `src/components/site/`, `src/lib/site/` | the website, built by `npm run build:site` and ignored by the app's build ([website](../../docs/website.md)) |
| `src/test/fixtures/`, `src/data/` | files the engine writes; regenerate with `./gradlew :archsim-engine:generate` |

## Tests

Unit tests sit beside the code (`*.test.ts`, `*.test.tsx`). A test that reads a file outside
`apps/web` must list it in `src/test/repository-reads.txt`, or it fails
([development](../../docs/development.md#ci)). The end-to-end tests start their own API, worker and
database on ports 8002 and 3002 ([CONTRIBUTING](../../CONTRIBUTING.md#checks));
`npm run e2e:capture` retakes the README's screenshots and demo GIF.

## UI rules

The studio borrows from a pro audio app: a transport in the top bar, Simulate as the record button,
chaos pads, the replay as an arrangement with one lane per part. For any new screen:

- Give the canvas the room: panels dock edge to edge and collapse. Nothing floats over content but
  the chaos pads, which are narrow and fold away.
- One type family, Geist, at 12, 13, 14, 16 and 20 px (display 28 and 40). Never below 12 px, but
  for 11 px badges on the canvas. Geist Mono only for code, YAML, ids and readouts (the transport's
  display, numbers on cards and lanes).
- Separate with space and tone, not lines: one hairline between regions, no cards inside cards.
- Colour means a part family: one system colour per family, as a solid tile with a white logo, in
  the library, on cards and on timeline lanes. Everything else stays neutral, red is for failures
  and missed objectives, and one accent marks primary actions, selection and focus.
- Parts are uniform cards: logo tile, name, one line of detail, a segmented utilisation meter. The
  rest goes in the inspector.
- An 8 px grid, 5 to 14 px radii, 32 and 36 px control heights.
- Short, sentence-case labels. Uppercase only for the transport display's tiny cell labels.
- Show status where the eye already is, in the top bar, and disclose detail progressively.
- Animate state changes only (traffic on links during a run and replay), and respect reduced
  motion.
- Keyboard first: the command palette, and shortcuts in tooltips.
