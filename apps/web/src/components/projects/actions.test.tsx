import { act, renderHook } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { Project, UpgradeChange } from "@/lib/types";
import { useProjectActions } from "./actions";

const importProject = vi.hoisted(() => vi.fn());
const toast = vi.hoisted(() => ({ success: vi.fn(), error: vi.fn(), warning: vi.fn() }));

vi.mock("next/navigation", () => ({ useRouter: () => ({ push: vi.fn() }) }));
vi.mock("@/lib/api", async (original) => {
  const actual = await original<typeof import("@/lib/api")>();
  return { ...actual, api: { ...actual.api, importProject } };
});
vi.mock("sonner", () => ({ toast }));

const pinned: UpgradeChange = {
  nodeId: null,
  scenarioId: null,
  setting: "siblingSpeed",
  message: "siblingSpeed: set to 1 for the design by the upgrade to schema 1.11, so its vCPUs stay whole cores, as before; clear it to count them as hyperthread pairs, the default from 1.11.",
};

const imported = (upgrades?: UpgradeChange[]) => ({ id: "p1", name: "Old", ...(upgrades ? { upgrades } : {}) }) as Project;

async function importFile() {
  const { result } = renderHook(() => useProjectActions());
  await act(() => result.current.importFile(new File(['{"schemaVersion": "1.10"}'], "old.json")));
}

describe("importing a file on the projects page (ADR-0139)", () => {
  beforeEach(() => vi.clearAllMocks());

  it("importFile_aDesignTheApiUpgraded_saysWhatTheUpgradeChanged", async () => {
    importProject.mockResolvedValue(imported([pinned]));

    await importFile();

    expect(toast.warning).toHaveBeenCalledWith("Importing this file changed it", expect.anything());
  });

  it("importFile_aCurrentDesign_saysNothingOfAnUpgrade", async () => {
    importProject.mockResolvedValue(imported());

    await importFile();

    expect(toast.success).toHaveBeenCalledWith("Imported “Old”");
    expect(toast.warning).not.toHaveBeenCalled();
  });
});
