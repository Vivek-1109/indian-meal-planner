import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { getActiveToken } from "../../lib/storage";
import { server } from "../../test/mswHandlers";
import { renderApp } from "../../test/renderApp";

describe("Authentication and 401 handling", () => {
  it("logs in user, persists JWT, and navigates to dashboard", async () => {
    const user = userEvent.setup();
    renderApp(["/login"], { authenticated: false });

    await user.type(screen.getByLabelText(/email address/i), "aarav@example.com");
    await user.type(screen.getByLabelText(/password/i), "SecretPass123!");
    await user.click(screen.getByRole("button", { name: /sign in/i }));

    await waitFor(() => {
      expect(screen.getByRole("heading", { name: /monthly budget ledger/i })).toBeInTheDocument();
    });
    expect(getActiveToken()).toBe("test-jwt-token");
  });

  it("maps backend ProblemDetail fieldErrors onto register form inputs", async () => {
    server.use(
      http.post("/api/v1/auth/register", () =>
        HttpResponse.json(
          {
            title: "Validation failed",
            status: 400,
            detail: "Invalid registration input",
            fieldErrors: [
              { field: "email", message: "Email is already registered" },
            ],
          },
          { status: 400 },
        ),
      ),
    );

    const user = userEvent.setup();
    renderApp(["/register"], { authenticated: false });

    await user.type(screen.getByLabelText(/full name/i), "Aarav Sharma");
    await user.type(screen.getByLabelText(/email address/i), "taken@example.com");
    await user.type(screen.getByLabelText(/password/i), "SecretPass123!");
    await user.click(screen.getByRole("button", { name: /create account/i }));

    expect(await screen.findByText(/email is already registered/i)).toBeInTheDocument();
  });

  it("clears token and redirects to login when any non-auth endpoint returns 401", async () => {
    server.use(
      http.get("/api/v1/budgets/:yearMonth/summary", () =>
        HttpResponse.json({ status: 401, title: "Unauthorized" }, { status: 401 }),
      ),
    );

    renderApp(["/"], { authenticated: true });

    await waitFor(() => {
      expect(screen.getByRole("heading", { name: /welcome back/i })).toBeInTheDocument();
    });
    expect(getActiveToken()).toBeNull();
  });
});

