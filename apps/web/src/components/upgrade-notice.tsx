"use client";

import { toast } from "sonner";
import type { UpgradeChange } from "@/lib/types";

/**
 * Says what upgrading a design to the current schema changed, by part and setting, in a notice that stays until it
 * is dismissed (ADR-0139). Nothing when the upgrade changed nothing.
 */
export function noticeUpgrades(title: string, upgrades: readonly UpgradeChange[] | undefined): void {
  if (!upgrades?.length) return;
  toast.warning(title, {
    description: (
      <ul className="list-disc space-y-1 pl-4">
        {upgrades.map((upgrade, i) => (
          <li key={i}>{upgrade.message}</li>
        ))}
      </ul>
    ),
    duration: Infinity,
    closeButton: true,
  });
}
