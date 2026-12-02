/**
 * The files in the repository outside the web app that the web tests may touch:
 * src/test/repository-reads.txt names them, and CI runs the Web job when one of them changes
 * (archsim-tools' RulesTests holds its rules to the list, ADR-0124). repository-reads.ts and the
 * test configuration's plugin refuse the others; this module only decides, so both can use it. It
 * is plain JavaScript so that vitest.config.mts loads it as Node would.
 */
import { readFileSync } from "node:fs";
import { isAbsolute, relative, resolve, sep } from "node:path";

/** The repository's root, four folders above this one. */
export const REPOSITORY = resolve(import.meta.dirname, "..", "..", "..", "..");

/** The list, as a path from the repository's root. */
export const LIST = "apps/web/src/test/repository-reads.txt";

/** @type {readonly string[]} The paths the list names, from the repository's root; a folder's ends in "/". */
export const LISTED = readFileSync(resolve(REPOSITORY, LIST), "utf8")
  .split(/\r?\n/)
  .map((line) => line.replace(/#.*/, "").trim())
  .filter((line) => line !== "");

const WEB = "apps/web";

/**
 * A path from the repository's root, with forward slashes: one outside it starts with "..".
 * @param {string} path
 * @returns {string}
 */
export function fromRoot(path) {
  return relative(REPOSITORY, resolve(path)).split(sep).join("/");
}

/**
 * Whether a web test may touch a path: one in the web app or outside the repository, or one the
 * list names, itself or in a folder it names.
 * @param {string} path
 * @param {readonly string[]} [listed]
 * @returns {boolean}
 */
export function mayTouch(path, listed = LISTED) {
  const file = fromRoot(path);
  if (file === ".." || file.startsWith("../") || isAbsolute(file)) return true;
  if (file === WEB || file.startsWith(`${WEB}/`)) return true;
  return listed.some((entry) => (entry.endsWith("/") ? `${file}/`.startsWith(entry) : file === entry));
}

/**
 * Why a test may not touch a path, and what to do about it.
 * @param {string} path
 * @returns {string}
 */
export function refusal(path) {
  const file = fromRoot(path) || "the repository's root";
  return (
    `a web test touched ${file}, in the repository outside the web app, which ${LIST} does not list: ` +
    "list it there, and give it a rule in archsim-tools' Rules that runs the Web job"
  );
}
