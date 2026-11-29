// @vitest-environment node
// In the node environment Vite loads a module from anywhere on disk: the test configuration's
// plugin is what refuses one from the repository outside the web app that the list does not name.
import { describe, expect, it } from "vitest";

import { REPOSITORY } from "./repository-files.mjs";

const inRepository = (path: string) => `${REPOSITORY.replaceAll("\\", "/")}/${path}`;

describe("a module a web test loads from the repository outside the web app", () => {
  it("is refused when the list does not name its file", async () => {
    await expect(import(/* @vite-ignore */ inRepository("CONTRIBUTING.md?raw"))).rejects.toThrow(
      "a web test touched CONTRIBUTING.md",
    );
  });

  it("loads when the list names its file", async () => {
    const readme = (await import(/* @vite-ignore */ inRepository("README.md?raw"))) as { default: string };

    expect(readme.default).toContain("ArchSim");
  });
});
