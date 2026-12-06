import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { AssumptionsTab } from "./AssumptionsTab";

describe("AssumptionsTab", () => {
  afterEach(cleanup);

  it("points to calibration, which has shipped, instead of calling it unbuilt", () => {
    render(<AssumptionsTab />);

    expect(screen.queryByText(/on the roadmap, not implemented/)).not.toBeInTheDocument();
    expect(screen.getByText(/calibrate the design from Prometheus metrics or OpenTelemetry traces/)).toBeInTheDocument();
  });
});
