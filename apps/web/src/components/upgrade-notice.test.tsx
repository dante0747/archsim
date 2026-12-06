import { render, screen } from "@testing-library/react";
import type { ReactElement } from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { UpgradeChange } from "@/lib/types";
import { noticeUpgrades } from "./upgrade-notice";

const toast = vi.hoisted(() => ({ warning: vi.fn() }));
vi.mock("sonner", () => ({ toast }));

const raised: UpgradeChange = {
  nodeId: "api",
  scenarioId: null,
  setting: "scaleIntervalS",
  message: "api.scaleIntervalS: 0.05 s raised to 0.1 s by the upgrade to schema 1.12, the shortest interval a periodic loop may have.",
};

describe("noticeUpgrades (ADR-0139)", () => {
  beforeEach(() => vi.clearAllMocks());

  it("noticeUpgrades_aDesignTheUpgradeChanged_saysEachChangeUntilDismissed", () => {
    noticeUpgrades("Opening this design changed it", [raised]);

    const [title, options] = toast.warning.mock.calls[0];
    render(options.description as ReactElement);
    expect(title).toBe("Opening this design changed it");
    expect(screen.getByText(raised.message)).toBeInTheDocument();
    expect(options).toMatchObject({ duration: Infinity, closeButton: true });
  });

  it("noticeUpgrades_aDesignTheUpgradeLeftAlone_saysNothing", () => {
    noticeUpgrades("Opening this design changed it", []);
    noticeUpgrades("Importing this file changed it", undefined);

    expect(toast.warning).not.toHaveBeenCalled();
  });
});
