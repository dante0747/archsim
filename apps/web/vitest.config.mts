import react from "@vitejs/plugin-react";
import { isAbsolute } from "node:path";
import { fileURLToPath } from "node:url";
import type { Plugin } from "vite";
import { defineConfig } from "vitest/config";

import { mayTouch, refusal } from "./src/test/repository-files.mjs";

// A module a test loads from the repository outside the web app fails it unless
// src/test/repository-reads.txt names the file: Vite reads modules itself, where
// repository-reads.ts does not see (ADR-0124).
function repositoryModules(): Plugin {
  return {
    name: "archsim-repository-modules",
    enforce: "pre",
    load(id) {
      const path = id.split("?")[0];
      if (isAbsolute(path) && !mayTouch(path)) this.error(refusal(path));
      return null;
    },
  };
}

export default defineConfig({
  plugins: [react(), repositoryModules()],
  resolve: {
    alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) },
  },
  test: {
    environment: "jsdom",
    // repository-reads.ts fails a test that touches a file in the repository outside the web app
    // that its list does not name
    setupFiles: ["./src/test/setup.ts", "./src/test/repository-reads.ts"],
    include: ["src/**/*.test.{ts,tsx}", "scripts/**/*.test.ts"],
  },
});
