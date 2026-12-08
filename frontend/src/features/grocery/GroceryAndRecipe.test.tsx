import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { getGroceryTicks } from "../../lib/storage";
import { renderApp } from "../../test/renderApp";

describe("Grocery List & Recipe Detail uncertainty", () => {
  it("shows two tabs, Price unavailable instead of zero, loose marker, and persists ticks", async () => {
    const user = userEvent.setup();
    renderApp(["/plans/700/groceries"]);

    expect(await screen.findByText(/Onion \(Pyaz\)/)).toBeInTheDocument();
    expect(screen.getByText(/Price unavailable/)).toBeInTheDocument();
    expect(screen.queryByText(/^₹0$/)).not.toBeInTheDocument();
    expect(screen.getByText(/Loose market increment assumed/i)).toBeInTheDocument();
    expect(screen.getByText(/Buy pack exceeds needed quantity/i)).toBeInTheDocument();

    const checkbox = screen.getByRole("checkbox", { name: /mark onion/i });
    await user.click(checkbox);
    expect(checkbox).toBeChecked();
    expect(getGroceryTicks(700)["201"]).toBe(true);

    await user.click(screen.getByRole("tab", { name: /monthly staples/i }));
    expect(await screen.findByText(/Toor Dal/)).toBeInTheDocument();
  });

  it("confirms shopping with optional receipt amount", async () => {
    const user = userEvent.setup();
    renderApp(["/plans/700/groceries"]);

    await user.click(await screen.findByRole("button", { name: /confirm shopping done/i }));
    expect(await screen.findByRole("dialog")).toBeInTheDocument();

    await user.type(screen.getByLabelText(/actual amount paid/i), "1350");
    await user.click(screen.getByRole("button", { name: /confirm spent/i }));

    await waitFor(() => {
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });
    expect(await screen.findByText(/shopping confirmed and recorded/i)).toBeInTheDocument();
  });

  it("displays recipe raw nutrition note and incomplete allergen warning", async () => {
    renderApp(["/recipes/302"]);

    expect(await screen.findByRole("heading", { name: /dal tadka/i })).toBeInTheDocument();
    expect(screen.getByText(/Incomplete allergen data/i)).toBeInTheDocument();
    expect(screen.getByText(/Raw-ingredient nutrition estimates before cooking losses/i)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /jeera rice/i })).toBeInTheDocument();
  });
});

