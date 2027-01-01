import { ReactFlowProvider } from "@xyflow/react";
import { fireEvent, render, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { TooltipProvider } from "@/components/ui/misc";
import type { ArchitectureDocument, Catalog, Project } from "@/lib/types";
import { useEditor } from "@/store/editor";
import catalogJson from "@/test/fixtures/catalog.json";
import starterJson from "@/test/fixtures/starter.json";
import { Canvas } from "./Canvas";

const project: Project = {
  id: "p1",
  name: "Starter",
  description: null,
  revision: 3,
  createdAt: "2026-01-01T00:00:00Z",
  updatedAt: "2026-01-01T00:00:00Z",
  nodeCount: 5,
  scenarioCount: 6,
  document: starterJson as unknown as ArchitectureDocument,
};

/** jsdom lays nothing out, so there is no size to report. */
class Observer {
  observe() {}
  unobserve() {}
  disconnect() {}
}

const partIds = () => useEditor.getState().nodes.map((n) => n.id);
const linkIds = () => useEditor.getState().edges.map((e) => e.id);

describe("the Delete key on the canvas", () => {
  beforeEach(() => {
    vi.stubGlobal("ResizeObserver", Observer);
    useEditor.getState().load(structuredClone(project), catalogJson as unknown as Catalog);
    render(
      <ReactFlowProvider>
        <TooltipProvider>
          <Canvas />
        </TooltipProvider>
      </ReactFlowProvider>,
    );
  });
  afterEach(() => vi.unstubAllGlobals());

  it("deletes a part and its links as one undo step", async () => {
    const [parts, links] = [partIds(), linkIds()];
    useEditor.getState().select({ nodeId: "cache" });

    fireEvent.keyDown(document, { key: "Delete", code: "Delete" });

    await waitFor(() => expect(partIds()).not.toContain("cache"));
    expect(linkIds()).toHaveLength(links.length - 1);
    useEditor.getState().undo();
    expect(partIds()).toEqual(parts);
    expect(linkIds()).toEqual(links);
  });

  it("forgets where the deleted part's settings came from", async () => {
    const assumed = { kind: "assumed" } as const;
    useEditor.setState((s) => ({ extras: { ...s.extras!, provenance: { "nodes/cache/ttlS": assumed, "nodes/api/replicas": assumed } } }));
    useEditor.getState().select({ nodeId: "cache" });

    fireEvent.keyDown(document, { key: "Delete", code: "Delete" });

    await waitFor(() => expect(partIds()).not.toContain("cache"));
    expect(Object.keys(useEditor.getState().extras!.provenance)).toEqual(["nodes/api/replicas"]);
  });

  it("deletes a link as one undo step", async () => {
    const links = linkIds();
    useEditor.getState().select({ edgeId: links[0] });

    fireEvent.keyDown(document, { key: "Delete", code: "Delete" });

    await waitFor(() => expect(linkIds()).toEqual(links.slice(1)));
    expect(useEditor.getState().dirty).toBe(true);
    useEditor.getState().undo();
    expect(linkIds()).toEqual(links);
  });
});
