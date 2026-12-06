import { describe, expect, it } from "vitest";
import upgradeCasesJson from "@/test/fixtures/upgrade-cases.json";
import { fromDocument, upgradeDesign } from "./document";
import type { ArchitectureDocument, UpgradeChange } from "./types";

/** The engine's upgrade of each case (archsim-engine's UpgradeCases, ./gradlew :archsim-engine:generate). */
const upgradeCases = upgradeCasesJson as unknown as {
  name: string;
  design: ArchitectureDocument;
  document: ArchitectureDocument;
  upgrades: UpgradeChange[];
}[];

describe("upgradeDesign, held to the engine's upgrade (ADR-0139)", () => {
  it.each(upgradeCases.map((c) => [c.name, c] as const))("%s: changes the values the engine changes", (_, c) => {
    const { document } = upgradeDesign(structuredClone(c.design));

    // the editor writes the current schema when it saves, not when it opens
    expect({ ...document, schemaVersion: c.document.schemaVersion }).toEqual(c.document);
  });

  it.each(upgradeCases.map((c) => [c.name, c] as const))("%s: says what it changed in the engine's words", (_, c) => {
    expect(upgradeDesign(structuredClone(c.design)).upgrades).toEqual(c.upgrades);
  });

  it("leaves the design it reads as it was", () => {
    const design = structuredClone(upgradeCases.find((c) => c.upgrades.length > 1)!.design);
    const read = structuredClone(design);

    upgradeDesign(design);

    expect(design).toEqual(read);
  });
});

describe("fromDocument", () => {
  it("gives what upgrading an older design changed", () => {
    const raised = upgradeCases.find((c) => c.upgrades.some((u) => u.scenarioId !== null))!;

    expect(fromDocument(structuredClone(raised.design)).upgrades).toEqual(raised.upgrades);
  });
});
