# archsim-mcp

ArchSim's [MCP](https://modelcontextprotocol.io) server, on the official MCP Java SDK
([ADR-0058](../docs/adr/0058-serve-mcp-with-the-official-mcp-java-sdk.md)). An AI coding agent
(Claude Code, Claude Desktop, Cursor and others) starts it over stdio to list part types and
templates, validate, analyze, simulate, compare, find the breaking point, export, import and
calibrate designs. [agents.md](../docs/agents.md) lists the tools and resources and how to add the
server to other clients.

```bash
./gradlew :archsim-mcp:installDist
claude mcp add archsim -- "$PWD/archsim-mcp/build/install/archsim-mcp/bin/archsim-mcp"
```

It runs on the Java 25 that `JAVA_HOME` names, else the `java` on the `PATH`.

## What it serves

The tools, resources, prompts and instructions are data, in
`src/main/resources/io/archsim/mcp/server.json`: names, descriptions, input and output schemas.
The guide the `design_from_diagram` prompt follows is `design-from-diagram.md` beside it.
A tool answers with `structuredContent` and the same as text. A refusal is a result marked
`isError`.

| Variable | What it sets | When unset |
| --- | --- | --- |
| `ARCHSIM_EXAMPLES_DIR` | The templates' folder; `archsim://docs/simulation-model` is `docs/simulation-model.md` beside it | The first `examples/` folder holding JSON above the server's files |
| `ARCHSIM_MCP_MAX_REQUESTS` | The requests a run may simulate, and so its event budget | 2,000,000 |
| `ARCHSIM_MCP_MAX_WALL_SECONDS` | The seconds a run may take | 120 |

A limit that is not a number stops the server from starting. A session keeps its last twenty runs
for `get_results` and `compare`. Standard output carries the protocol only. The server reads one
message per line and stops when its input ends, without answering requests still waiting: a
client reads each answer before it closes the server's input.

## Tests

```bash
./gradlew :archsim-mcp:test
```

`McpSessionTests` replays a recorded stdio session (`session.json.gz`: 55 requests covering the
handshake, the listings, every resource, every tool and its refusals) against the server in
process, and compares each answer. The session was recorded from the Python server before the
Java port and is not recorded again; when an intended change breaks it, see
[When a parity test fails](../docs/development.md#when-a-parity-test-fails). The other tests cover
the settings, the runs a session keeps, input handling and what the session cannot show.
