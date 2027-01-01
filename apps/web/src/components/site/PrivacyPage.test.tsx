import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { PrivacyPage } from "./PrivacyPage";

// vitest runs in apps/web
const repo = (path: string) => readFileSync(resolve(process.cwd(), "../..", path), "utf8");

describe("the website's privacy notice", () => {
  it("names who runs the site and how to reach them, as the code of conduct already does", () => {
    render(<PrivacyPage />);

    expect(screen.getByRole("heading", { level: 1 })).toHaveTextContent("Privacy");
    expect(screen.getByRole("main")).toHaveTextContent("Majid Abarghooei");
    const contact = screen.getByRole("link", { name: "abarghooeimajid@gmail.com" });
    expect(contact).toHaveAttribute("href", "mailto:abarghooeimajid@gmail.com");
    expect(repo("CODE_OF_CONDUCT.md")).toContain("abarghooeimajid@gmail.com");
  });

  it("covers who runs it, who serves it, what stays in the browser and servers people host", () => {
    render(<PrivacyPage />);

    const headings = screen.getAllByRole("heading", { level: 2 }).map((h) => h.textContent);
    expect(headings).toEqual(["Who runs it", "Who serves it", "In your browser", "If you host ArchSim"]);
  });

  it("describes the website alone, not a hosted demo", () => {
    render(<PrivacyPage />);

    expect(screen.getByRole("main")).toHaveTextContent("no analytics, no cookies and no third-party scripts");
    expect(screen.getByRole("main")).not.toHaveTextContent(/demo|app\.archsim\.io|sandbox|Vultr/i);
  });

  it("links a server's own privacy guidance, which the deployment guide has", () => {
    render(<PrivacyPage />);

    expect(screen.getByRole("link", { name: "what a server stores" })).toHaveAttribute("href", "/docs/deployment/#13-privacy");
  });
});
