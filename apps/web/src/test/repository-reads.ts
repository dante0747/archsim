// Loaded before every test file: a call to one of node:fs's functions that read, list or check a
// path fails the test when the path is in the repository outside the web app and
// src/test/repository-reads.txt does not name it (repository-files.mjs decides). CI runs the Web
// job for the files the list names (ADR-0124), so a test cannot quietly come to depend on another.
// It sees only this process's node:fs calls: not a module Vite loads (the test configuration's
// plugin refuses those), a native module's own reads, a process a test starts, or a refusal the
// code under test catches.
import fs from "node:fs";
import { syncBuiltinESMExports } from "node:module";
import { resolve } from "node:path";
import { fileURLToPath } from "node:url";

import { mayTouch, refusal } from "./repository-files.mjs";

type Functions = Record<string | symbol, unknown>;

// a path as node:fs takes one: a string, a file URL or a Buffer
function pathOf(target: unknown): string | undefined {
  if (typeof target === "string") return target;
  if (target instanceof URL) return fileURLToPath(target);
  if (Buffer.isBuffer(target)) return target.toString();
  return undefined;
}

function refuseUnlisted(target: unknown) {
  const path = pathOf(target);
  if (path !== undefined && !mayTouch(path)) throw new Error(refusal(path));
}

// a glob's patterns, as paths from its folder (its cwd option, or this process's)
function refuseUnlistedPatterns(patterns: unknown, options: unknown) {
  const cwd = pathOf((options as { cwd?: unknown } | undefined)?.cwd) ?? process.cwd();
  for (const pattern of Array.isArray(patterns) ? patterns : [patterns]) {
    if (typeof pattern === "string") refuseUnlisted(resolve(cwd, pattern));
  }
}

type Fn = (...args: unknown[]) => unknown;
type Refuse = (first: unknown, second: unknown) => void;

const refuseFirst: Refuse = (first) => refuseUnlisted(first);

// each function guarded so far, by the function it guards: one may hold another that holds it
const wrappers = new WeakMap<Fn, Fn>();

// a function that refuses before it runs; it keeps its own properties, and those that are
// functions refuse too (realpathSync.native, exists' promisified form)
function guarded(original: Fn, refuse: Refuse): Fn {
  const known = wrappers.get(original);
  if (known) return known;
  const wrapper = function (this: unknown, ...args: unknown[]) {
    refuse(args[0], args[1]);
    return Reflect.apply(original, this, args);
  };
  wrappers.set(original, wrapper);
  for (const key of Reflect.ownKeys(original)) {
    if (key === "length" || key === "name" || key === "prototype") continue;
    const property = Object.getOwnPropertyDescriptor(original, key) as PropertyDescriptor;
    if (typeof property.value === "function") property.value = guarded(property.value as Fn, refuse);
    Object.defineProperty(wrapper, key, property);
  }
  return wrapper;
}

// each named function of a module, guarded; a name it lacks is a mistake here
function guard(module: Functions, names: readonly string[], refuse: Refuse = refuseFirst) {
  for (const name of names) {
    const original = module[name];
    if (typeof original !== "function") throw new Error(`node:fs has no function ${name} to guard`);
    module[name] = guarded(original as Fn, refuse);
  }
}

// the names a module has: glob, globSync and fs.promises.glob arrived in Node 22, and the web
// app's package.json still allows Node 20
function present(module: Functions, names: readonly string[]): string[] {
  return names.filter((name) => typeof module[name] === "function");
}

// once a process: test files that share a worker share its node:fs
const GUARDED = Symbol.for("archsim.repositoryReads");
const fsModule = fs as unknown as Functions;
if (!fsModule[GUARDED]) {
  fsModule[GUARDED] = true;
  guard(fsModule, [
    "readFileSync",
    "readFile",
    "createReadStream",
    "openSync",
    "open",
    "openAsBlob",
    "copyFileSync",
    "copyFile",
    "cpSync",
    "cp",
    "readdirSync",
    "readdir",
    "opendirSync",
    "opendir",
    "existsSync",
    "exists",
    "statSync",
    "stat",
    "lstatSync",
    "lstat",
    "accessSync",
    "access",
    "realpathSync",
    "realpath",
  ]);
  guard(fsModule, present(fsModule, ["globSync", "glob"]), refuseUnlistedPatterns);
  const promises = fs.promises as unknown as Functions;
  guard(promises, ["readFile", "open", "copyFile", "cp", "readdir", "opendir", "stat", "lstat", "access", "realpath"]);
  guard(promises, present(promises, ["glob"]), refuseUnlistedPatterns);
  // tests import these by name from node:fs and node:fs/promises
  syncBuiltinESMExports();
}
