import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { renderApp } from "../../test/renderApp";

describe("Meal Plan View, Allergy Disclaimer & Safe Swap", () => {
  it("displays day-by-day meals, leftover badge, allergy disclaimer, and allows swapping", async () => {
    const user = userEvent.setup();
    renderApp(["/plans/700"]);

    expect(await screen.findByText(/Safety notice: allergen metadata/i)).toBeInTheDocument();
    expect(screen.getByText(/Leftover batch/i)).toBeInTheDocument();
    expect(screen.getByText(/Solver: OPTIMIZED \(42ms\)/i)).toBeInTheDocument();
    expect(screen.getByText(/Kanda Poha/)).toBeInTheDocument();

    const swapButtons = screen.getAllByRole("button", { name: /swap/i });
    await user.click(swapButtons[1]!);

    expect(await screen.findByRole("dialog")).toBeInTheDocument();
    expect(await screen.findByText(/Moong Dal Fry/)).toBeInTheDocument();
    expect(screen.getByText(/Saves ₹55/)).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /apply swap/i }));

    await waitFor(() => {
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });
    expect(await screen.findByText(/Moong Dal Fry/)).toBeInTheDocument();
  });

  it("saves DRAFT plan and confirms budget committed", async () => {
    const user = userEvent.setup();
    renderApp(["/plans/700"]);

    const saveBtn = await screen.findByRole("button", { name: /save plan & commit budget/i });
    await user.click(saveBtn);

    expect(await screen.findByText(/Plan saved and budget committed/i)).toBeInTheDocument();
  });
});

