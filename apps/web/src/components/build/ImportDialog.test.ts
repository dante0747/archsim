import { describe, expect, it } from "vitest";
import { guessFormat } from "./ImportDialog";

describe("import format detection", () => {
  it("recognises compose files, Kubernetes manifests and Terraform JSON", () => {
    expect(guessFormat("docker-compose.yml", "name: shop\nservices:\n  api:\n    image: x\n")).toBe("compose");
    expect(guessFormat("app.yaml", "apiVersion: apps/v1\nkind: Deployment\nmetadata: {name: api}\n")).toBe("k8s");
    expect(guessFormat("plan.json", '{"format_version": "1.2"}')).toBe("terraform");
    expect(guessFormat("plan.txt", '  {"planned_values": {}}')).toBe("terraform");
  });

  it("recognises Mermaid flowcharts, alone or in markdown", () => {
    expect(guessFormat("arch.mmd", "flowchart LR\n  a --> b\n")).toBe("mermaid");
    expect(guessFormat("notes.txt", "%% the shop\ngraph TD\n  a --> b\n")).toBe("mermaid");
    expect(guessFormat("rfc.md", "# RFC 42\n\n```mermaid\nflowchart LR\n  a --> b\n```\n")).toBe("mermaid");
    expect(guessFormat("diagram.txt", "---\ntitle: Shop\n---\nflowchart LR\n  a --> b\n")).toBe("mermaid");
  });

  it("recognises C4 diagrams, in PlantUML or Mermaid", () => {
    expect(guessFormat("context.puml", "@startuml\n!include <C4/C4_Context>\n@enduml\n")).toBe("c4");
    expect(guessFormat("c4.txt", 'C4Container\n  Container(api, "API", "Go")\n')).toBe("c4");
    expect(guessFormat("rfc.md", '```plantuml\nPerson(user, "User")\n```\n')).toBe("c4");
  });

  it("leaves the choice to the user when it cannot tell", () => {
    expect(guessFormat("notes.yaml", "hello: world\n")).toBeNull();
  });
});
