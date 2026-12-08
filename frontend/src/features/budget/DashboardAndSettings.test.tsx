import { screen } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { server } from "../../test/mswHandlers";
import { renderApp } from "../../test/renderApp";

describe("Dashboard & 403/404 handling", () => {
  it("renders INR ledger figures using Indian digit grouping and staples/fresh split", async () => {
    renderApp(["/"]);

    expect(await screen.findByText(/₹6,000/)).toBeInTheDocument();
    expect(screen.getByText(/₹3,900/)).toBeInTheDocument();
    expect(screen.getByText(/21 days/)).toBeInTheDocument();
    expect(screen.getByText(/Staples bucket \(30%\)/)).toBeInTheDocument();
    expect(screen.getByRole("progressbar")).toBeInTheDocument();
  });

  it("prompts onboarding when monthly budget returns 404", async () => {
    server.use(
      http.get("/api/v1/budgets/:yearMonth/summary", () =>
        HttpResponse.json({ status: 404, title: "Not found" }, { status: 404 }),
      ),
    );

    renderApp(["/"]);

    expect(await screen.findByText(/food budget first/i)).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: /configure monthly budget/i }),
    ).toBeInTheDocument();
  });

  it("renders friendly 403 view when user accesses unauthorized household resource", async () => {
    server.use(
      http.get("/api/v1/meal-plans/:id", () =>
        HttpResponse.json(
          { status: 403, title: "Forbidden", detail: "Not your household" },
          { status: 403 },
        ),
      ),
    );

    renderApp(["/plans/999"]);

    expect(await screen.findByRole("heading", { name: /access denied \(403\)/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /return to my household/i })).toBeInTheDocument();
  });
});

