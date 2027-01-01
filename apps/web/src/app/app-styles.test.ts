// @vitest-environment node
/** The app's stylesheet (globals.css), compiled as the build compiles it. */
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { compile } from "@tailwindcss/node";
import { expect, it } from "vitest";

it("layers React Flow's styles over Tailwind's reset and under its utilities", async () => {
  const stylesheet = join(import.meta.dirname, "globals.css");
  const compiler = await compile(readFileSync(stylesheet, "utf8"), { base: dirname(stylesheet), from: stylesheet, onDependency: () => {} });

  const css = compiler.build([]);

  // Layers rank in the order the stylesheet first names them.
  const named = [...css.matchAll(/@layer ([^;{]+)[;{]/g)].flatMap(([, names]) => names.split(",").map((name) => name.trim()));
  const ranked = [...new Set(named)].filter((name) => ["base", "xyflow", "utilities"].includes(name));
  expect(ranked).toEqual(["base", "xyflow", "utilities"]);
});
