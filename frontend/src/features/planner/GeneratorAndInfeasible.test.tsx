import { fireEvent, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { mockInfeasiblePlan, server } from "../../test/mswHandlers";
import { renderApp } from "../../test/renderApp";

describe("Plan Generator & INFEASIBLE UX", () => {
  it("shows prorated fresh allowance preview and rejects windows longer than 31 days", async () => {
    renderApp(["/generate"]);

    expect(await screen.findByText(/₹950/)).toBeInTheDocument();
    expect(screen.getByText(/₹1,355/)).toBeInTheDocument();

    const startInput = screen.getByLabelText(/start date/i);
    const endInput = screen.getByLabelText(/end date/i);
    fireEvent.change(startInput, { target: { value: "2026-12-01" } });
    fireEvent.change(endInput, { target: { value: "2027-01-10" } });

    expect(await screen.findByRole("alert")).toHaveTextContent(/maximum planning window is 31 days/i);
    expect(screen.getByRole("button", { name: /generate meal plan/i })).toBeDisabled();
  });

  it("searches already-have ingredients and adds editable gram quantity", async () => {
    const user = userEvent.setup();
    renderApp(["/generate"]);

    const search = await screen.findByPlaceholderText(/search ingredients/i);
    await user.type(search, "pyaz");

    const addButtons = await screen.findAllByRole("button", { name: /^add$/i });
    await user.click(addButtons[0]!);

    expect(screen.getByLabelText(/quantity in grams for onion/i)).toHaveValue(500);
  });

  it("treats INFEASIBLE as helpful screen with rupee shortfall and one-tap fix prefill", async () => {
    server.use(
      http.post("/api/v1/meal-plans/generate", () => HttpResponse.json(mockInfeasiblePlan)),
    );

    const user = userEvent.setup();
    renderApp(["/generate"]);

    await screen.findByText(/₹950/);
    await user.click(screen.getByRole("button", { name: /generate meal plan/i }));

    expect(await screen.findByRole("heading", { name: /no budget-safe plan fit these limits/i })).toBeInTheDocument();
    expect(screen.getByText(/₹320/)).toBeInTheDocument();

    const repeatFix = screen.getByRole("link", { name: /allow more repeats in window/i });
    await user.click(repeatFix);

    await waitFor(() => {
      expect(screen.getByLabelText(/max repeats per window/i)).toHaveValue(6);
    });
  });
});

