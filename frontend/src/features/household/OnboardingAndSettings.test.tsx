import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { mockUser, server } from "../../test/mswHandlers";
import { renderApp } from "../../test/renderApp";

describe("Onboarding wizard & Settings page", () => {
  it("resumes saved onboarding step and enforces allergy disclaimer", async () => {
    server.use(http.get("/api/v1/households", () => HttpResponse.json([])));
    const user = userEvent.setup();

    renderApp(["/onboarding"]);

    const nameInput = await screen.findByLabelText(/household name/i);
    await user.clear(nameInput);
    await user.type(nameInput, "Koramangala Shared Flat");

    // Once created, subsequent households query returns the newly created household
    server.use(
      http.get("/api/v1/households", () =>
        HttpResponse.json([
          {
            id: 20,
            name: "Koramangala Shared Flat",
            location: "Bengaluru",
            ownerUserId: mockUser.id,
            members: [
              {
                id: 200,
                householdId: 20,
                displayName: "Aarav Sharma",
                ageGroup: "ADULT",
                primary: true,
              },
            ],
          },
        ]),
      ),
    );

    await user.click(screen.getByRole("button", { name: /save & continue/i }));

    expect(await screen.findByRole("button", { name: /add member/i })).toBeInTheDocument();

    // Jump to Diet & Allergies step
    await user.click(screen.getByRole("button", { name: /3\. diet & allergies/i }));
    expect(await screen.findByText(/Safety notice: allergen metadata/i)).toBeInTheDocument();
  });

  it("adds a member and deletes a draft plan on settings page", async () => {
    const user = userEvent.setup();
    server.use(
      http.post("/api/v1/households/:id/members", () =>
        HttpResponse.json(
          {
            id: 101,
            householdId: 10,
            displayName: "Rohan",
            ageGroup: "ADULT",
            primary: false,
          },
          { status: 201 },
        ),
      ),
    );

    renderApp(["/settings"]);

    expect(await screen.findByRole("heading", { name: /household & ledger settings/i })).toBeInTheDocument();
    await user.type(screen.getByLabelText(/new member name/i), "Rohan");
    await user.click(screen.getByRole("button", { name: /add member/i }));

    expect(await screen.findByText(/member added\./i)).toBeInTheDocument();

    const deleteBtn = screen.getByRole("button", { name: /delete/i });
    await user.click(deleteBtn);
    await waitFor(() => {
      expect(screen.getByText(/meal plan deleted/i)).toBeInTheDocument();
    });
  });
});

