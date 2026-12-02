import fs, {
  copyFileSync,
  existsSync,
  mkdtempSync,
  openAsBlob,
  readdirSync,
  readFileSync,
  realpathSync,
  rmSync,
  statSync,
  writeFileSync,
} from "node:fs";
import { readdir, readFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { pathToFileURL } from "node:url";
import { afterEach, beforeEach, describe, expect, it } from "vitest";

import { LISTED, mayTouch, REPOSITORY } from "./repository-files.mjs";

const at = (path: string) => resolve(REPOSITORY, path);

describe("the files in the repository outside the web app that a web test touches", () => {
  it("may be a file the list names", () => {
    expect(readFileSync(at("gradle.properties"), "utf8")).toMatch(/^version=/m);
  });

  it("may be a folder the list names", () => {
    expect(readdirSync(at("examples"))).toContain("cache-aside-starter.json");
  });

  it("may be one of the web app's", () => {
    expect(existsSync(at("apps/web/package.json"))).toBe(true);
  });

  it("is refused, naming the file and the list, when the list does not name it", () => {
    expect(() => readFileSync(at("CONTRIBUTING.md"), "utf8")).toThrow(
      "a web test touched CONTRIBUTING.md, in the repository outside the web app, which " +
        "apps/web/src/test/repository-reads.txt does not list",
    );
  });

  it.each([
    ["readFileSync of a file URL", () => readFileSync(pathToFileURL(at("CONTRIBUTING.md")))],
    ["readFileSync of a Buffer", () => readFileSync(Buffer.from(at("CONTRIBUTING.md")))],
    ["readFile from node:fs/promises", () => readFile(at("CONTRIBUTING.md"))],
    ["readdirSync of a folder the list does not name", () => readdirSync(at("docs"))],
    ["readdir from node:fs/promises", () => readdir(at("docs"))],
    ["existsSync", () => existsSync(at("CONTRIBUTING.md"))],
    ["statSync", () => statSync(at("CONTRIBUTING.md"))],
    ["realpathSync", () => realpathSync(at("CONTRIBUTING.md"))],
    ["realpathSync.native", () => realpathSync.native(at("CONTRIBUTING.md"))],
    ["copyFileSync", () => copyFileSync(at("CONTRIBUTING.md"), join(tmpdir(), "archsim-never-copied.md"))],
    ["openAsBlob", () => openAsBlob(at("CONTRIBUTING.md"))],
  ])("is refused by %s", (_, touch) => {
    expect(touch).toThrow("a web test touched");
  });

  // Node 22 added globs to node:fs, and the web app's package.json still allows Node 20
  it.runIf(typeof fs.globSync === "function")("is refused by a glob of such files", () => {
    expect(() => fs.globSync("docs/*.md", { cwd: REPOSITORY })).toThrow("a web test touched docs/*.md");
  });

  it("is never a path the repository does not have, among those the list names", () => {
    expect(LISTED.filter((path) => !existsSync(at(path)))).toEqual([]);
  });

  describe("outside the repository", () => {
    let scratch: string;

    beforeEach(() => {
      scratch = mkdtempSync(join(tmpdir(), "archsim-reads-"));
    });

    afterEach(() => {
      rmSync(scratch, { recursive: true, force: true });
    });

    it("may be any file", () => {
      writeFileSync(join(scratch, "note.txt"), "a note");

      expect(readFileSync(join(scratch, "note.txt"), "utf8")).toBe("a note");
    });
  });
});

describe("mayTouch", () => {
  it.each([
    ["a file the list names", "README.md", true, ["README.md"]],
    ["a file whose name only starts with one the list names", "README.md.orig", false, ["README.md"]],
    ["a file in a folder the list names", "examples/queueing-lab.json", true, ["examples/"]],
    ["a folder the list names", "examples", true, ["examples/"]],
    ["a folder whose name only starts with one the list names", "examples-old/a.json", false, ["examples/"]],
    ["the repository's root", "", false, ["examples/"]],
    ["a file of the web app's", "apps/web/src/app/page.tsx", true, []],
    ["a file beside the web app", "apps/website/page.tsx", false, []],
    ["a file outside the repository", "../elsewhere.txt", true, []],
  ])("%s: mayTouch(%s) is %s", (_, path, allowed, listed) => {
    expect(mayTouch(at(path), listed)).toBe(allowed);
  });
});
