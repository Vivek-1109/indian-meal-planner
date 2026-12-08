import { expect, test, type Page } from "@playwright/test";

const LIVE_STACK = process.env.E2E_LIVE_STACK === "true";

async function installMockRoutesIfNeeded(page: Page) {
  if (LIVE_STACK) return;

  let householdCreated = false;
  let planSaved = false;
  let planShopped = false;
  let planSwapped = false;

  const yearMonth = new Date().toISOString().slice(0, 7);
  const user = {
    id: 1,
    email: "student@example.com",
    fullName: "Diya Nair",
    createdAt: "2026-12-01T00:00:00Z",
  };
  const household = {
    id: 11,
    name: "Hostel Wing B",
    location: "Bengaluru",
    ownerUserId: 1,
    members: [
      {
        id: 101,
        householdId: 11,
        linkedUserId: 1,
        displayName: "Diya Nair",
        ageGroup: "ADULT",
        primary: true,
      },
    ],
  };

  await page.route("**/api/v1/**", async (route) => {
    const req = route.request();
    const url = new URL(req.url());
    const path = url.pathname;
    const method = req.method();

    if (path === "/api/v1/auth/register" && method === "POST") {
      return route.fulfill({
        status: 201,
        contentType: "application/json",
        body: JSON.stringify({
          accessToken: "e2e-jwt-token",
          tokenType: "Bearer",
          expiresInSeconds: 86400,
          user,
        }),
      });
    }
    if (path === "/api/v1/users/me") {
      return route.fulfill({ json: user });
    }
    if (path === "/api/v1/households" && method === "GET") {
      return route.fulfill({ json: householdCreated ? [household] : [] });
    }
    if (path === "/api/v1/households" && method === "POST") {
      householdCreated = true;
      return route.fulfill({ status: 201, json: household });
    }
    if (path === "/api/v1/diet-profiles") {
      return route.fulfill({
        json: [
          { id: 1, code: "VEGETARIAN", name: "Vegetarian", description: "Veg only", system: true },
        ],
      });
    }
    if (path === "/api/v1/households/11/diet") {
      return route.fulfill({
        json: {
          householdId: 11,
          members: [
            {
              memberId: 101,
              displayName: "Diya Nair",
              dietProfileCodes: ["VEGETARIAN"],
              exclusions: [],
              allergenTags: [],
            },
          ],
          preferences: {
            likedCuisines: ["north_indian"],
            maxSpice: 3,
            maxCookMin: 40,
            equipment: ["pan", "pressure_cooker"],
            plannedSlots: ["LUNCH", "DINNER"],
            maxRepeatsPerWindow: 4,
          },
        },
      });
    }
    if (path.startsWith("/api/v1/budgets/") && path.endsWith("/summary")) {
      return route.fulfill({
        json: {
          id: 51,
          householdId: 11,
          yearMonth,
          totalPaise: 600_000,
          staplesSharePct: 35,
          monthlyFreshAllocationPaise: 390_000,
          monthlyStaplesAllocationPaise: 210_000,
          spentPaise: planShopped ? 142_000 : 0,
          committedPaise: planSaved && !planShopped ? 142_000 : 0,
          remainingPaise: planShopped || planSaved ? 458_000 : 600_000,
          freshSpentPaise: planShopped ? 96_000 : 0,
          freshCommittedPaise: planSaved && !planShopped ? 96_000 : 0,
          remainingFreshPaise: planShopped || planSaved ? 294_000 : 390_000,
          staplesSpentPaise: planShopped ? 46_000 : 0,
          staplesCommittedPaise: planSaved && !planShopped ? 46_000 : 0,
          remainingStaplesPaise: planShopped || planSaved ? 164_000 : 210_000,
          daysInMonth: 31,
          daysElapsed: 8,
          daysLeft: 23,
          dailyRemainingAllowancePaise: 19_913,
        },
      });
    }
    if (path.startsWith("/api/v1/budgets/") && method === "PUT") {
      return route.fulfill({ json: { id: 51, householdId: 11, totalPaise: 600_000 } });
    }
    if (path === "/api/v1/budgets/window-preview") {
      return route.fulfill({
        json: {
          householdId: 11,
          windowDays: 7,
          freshBudgetPaise: 90_000,
          staplesBudgetPaise: 48_000,
          totalBudgetPaise: 138_000,
        },
      });
    }
    if (path === "/api/v1/meal-plans" && method === "GET") {
      return route.fulfill({ json: [] });
    }
    if (path === "/api/v1/meal-plans/generate" && method === "POST") {
      return route.fulfill({
        json: {
          id: 800,
          householdId: 11,
          startDate: "2026-12-08",
          endDate: "2026-12-14",
          status: "DRAFT",
          algorithmUsed: "OPTIMIZED",
          runtimeMs: 35,
          windowBudgetPaise: 138_000,
          freshBudgetPaise: 90_000,
          estConsumptionCostPaise: 115_000,
          freshConsumptionCostPaise: 78_000,
          staplesConsumptionCostPaise: 37_000,
          estConsumptionCostRangeLowPaise: 105_000,
          estConsumptionCostRangeHighPaise: 126_000,
          anyMissingPrice: false,
          dailyCosts: [
            {
              planDate: "2026-12-08",
              estConsumptionCostPaise: 16_500,
              costRangeLowPaise: 15_000,
              costRangeHighPaise: 18_200,
            },
          ],
          items: [
            {
              id: 1,
              planDate: "2026-12-08",
              slot: "LUNCH",
              role: "DAL_OR_PROTEIN",
              recipeId: 302,
              recipeName: "Dal Tadka",
              servings: 1,
              leftover: false,
              cookMin: 25,
              allergenDataComplete: true,
            },
          ],
        },
      });
    }
    if (path === "/api/v1/meal-plans/800/items/1/swap-candidates") {
      return route.fulfill({
        json: {
          planId: 800,
          planItemId: 1,
          candidates: [
            {
              recipeId: 305,
              recipeName: "Moong Dal Fry",
              cuisine: "north_indian",
              cookMin: 20,
              spiceLevel: 2,
              newConsumptionCostPaise: 110_000,
              costDeltaPaise: -5_000,
              withinBudget: true,
              missingPrice: false,
            },
          ],
        },
      });
    }
    if (path === "/api/v1/meal-plans/800/swap" && method === "POST") {
      planSwapped = true;
      return route.fulfill({
        json: {
          id: 800,
          householdId: 11,
          startDate: "2026-12-08",
          endDate: "2026-12-14",
          status: planSaved ? "SAVED" : "DRAFT",
          algorithmUsed: "OPTIMIZED",
          windowBudgetPaise: 138_000,
          freshBudgetPaise: 90_000,
          estConsumptionCostPaise: 110_000,
          items: [
            {
              id: 1,
              planDate: "2026-12-08",
              slot: "LUNCH",
              role: "DAL_OR_PROTEIN",
              recipeId: 305,
              recipeName: "Moong Dal Fry",
              servings: 1,
              leftover: false,
              cookMin: 20,
              allergenDataComplete: true,
            },
          ],
        },
      });
    }
    if (path === "/api/v1/meal-plans/800/save" && method === "POST") {
      planSaved = true;
      return route.fulfill({
        json: {
          id: 800,
          status: "SAVED",
          startDate: "2026-12-08",
          endDate: "2026-12-14",
          windowBudgetPaise: 138_000,
          estConsumptionCostPaise: 110_000,
          items: [
            {
              id: 1,
              planDate: "2026-12-08",
              slot: "LUNCH",
              role: "DAL_OR_PROTEIN",
              recipeId: 305,
              recipeName: "Moong Dal Fry",
              servings: 1,
            },
          ],
        },
      });
    }
    if (path === "/api/v1/meal-plans/800" && method === "GET") {
      return route.fulfill({
        json: {
          id: 800,
          householdId: 11,
          startDate: "2026-12-08",
          endDate: "2026-12-14",
          status: planShopped ? "CONFIRMED_SHOPPED" : planSaved ? "SAVED" : "DRAFT",
          windowBudgetPaise: 138_000,
          estConsumptionCostPaise: planSwapped ? 110_000 : 115_000,
          items: [
            {
              id: 1,
              planDate: "2026-12-08",
              slot: "LUNCH",
              role: "DAL_OR_PROTEIN",
              recipeId: planSwapped ? 305 : 302,
              recipeName: planSwapped ? "Moong Dal Fry" : "Dal Tadka",
              servings: 1,
            },
          ],
        },
      });
    }
    if (path === "/api/v1/meal-plans/800/grocery-list") {
      return route.fulfill({
        json: {
          planId: 800,
          totalConsumptionCostPaise: 110_000,
          totalPurchaseCostPaise: 142_000,
          freshItems: [
            {
              ingredientId: 201,
              ingredientName: "Onion (Pyaz)",
              qtyNeededG: 1000,
              alreadyHaveG: 0,
              qtyToBuyG: 1000,
              packages: 1,
              packageSizeG: 1000,
              purchaseCostPaise: 4_500,
              confidence: "HIGH",
              priceSource: "GOVT_RETAIL",
              priceMissing: false,
            },
          ],
          stapleItems: [
            {
              ingredientId: 202,
              ingredientName: "Toor Dal",
              qtyNeededG: 500,
              alreadyHaveG: 0,
              qtyToBuyG: 500,
              packages: 1,
              packageSizeG: 500,
              purchaseCostPaise: 8_000,
              confidence: "HIGH",
              priceSource: "GOVT_RETAIL",
              priceMissing: false,
              staple: true,
            },
          ],
        },
      });
    }
    if (path === "/api/v1/meal-plans/800/confirm-shopping" && method === "POST") {
      planShopped = true;
      return route.fulfill({
        json: { id: 800, status: "CONFIRMED_SHOPPED" },
      });
    }

    return route.fulfill({ status: 404, json: { title: "Unmocked E2E endpoint" } });
  });
}

test("complete mobile flow: register, onboard, generate, swap, save, grocery tick, confirm shopping, ledger check", async ({
  page,
}) => {
  await installMockRoutesIfNeeded(page);
  const uniqueEmail = `e2e-${Date.now()}@example.com`;

  await page.goto("/register");
  await page.getByLabel(/full name/i).fill("Diya Nair");
  await page.getByLabel(/email address/i).fill(uniqueEmail);
  await page.getByLabel(/password/i).fill("E2eSecretPass1!");
  await page.getByRole("button", { name: /create account/i }).click();

  await page.waitForURL(/\/(onboarding)?$/, { timeout: 15_000 });
  if (!page.url().includes("/onboarding")) {
    await page.goto("/onboarding");
  }

  // Step 1: Household
  await expect(page.getByLabel(/household name/i)).toBeVisible();
  await page.getByLabel(/household name/i).fill("Hostel Wing B");
  await page.getByRole("button", { name: /save & continue/i }).click();

  // Step 2: Members -> Step 3: Diet -> Step 4: Cooking Prefs -> Step 5: Monthly Budget
  await expect(page.getByRole("heading", { name: /household members/i })).toBeVisible();
  await page.getByRole("button", { name: /save & continue/i }).click();

  await expect(page.getByText(/safety notice: allergen metadata/i)).toBeVisible();
  await page.getByRole("button", { name: /save & continue/i }).click();

  await expect(page.getByLabel(/max repeats per window/i)).toBeVisible();
  await page.getByLabel(/max repeats per window/i).fill("6");
  await page.getByRole("button", { name: /save & continue/i }).click();

  await expect(page.getByLabel(/total monthly budget/i)).toBeVisible();
  await page.getByLabel(/total monthly budget/i).fill("12000");
  await page.getByRole("button", { name: /finish & go to dashboard/i }).click();

  await expect(page.getByRole("heading", { name: /monthly budget ledger/i })).toBeVisible();

  // Verify no horizontal overflow at 375px mobile width
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth > window.innerWidth + 1,
  );
  expect(overflow).toBe(false);

  // Generate 7-day meal plan
  await page.getByRole("link", { name: /generate meal plan/i }).click();
  await page.getByRole("button", { name: /generate meal plan/i }).click();

  await expect(page.getByText(/safety notice: allergen metadata/i)).toBeVisible();

  // Swap first available meal item
  await page.getByRole("button", { name: /swap/i }).first().click();
  await expect(page.getByRole("dialog")).toBeVisible();
  await page.getByRole("button", { name: /apply swap/i }).first().click();

  // Save plan
  await page.getByRole("button", { name: /save plan & commit budget/i }).click();
  await expect(page.getByText(/plan saved and budget committed/i)).toBeVisible();

  // Grocery list -> tick off item -> reload -> confirm shopping
  await page.getByRole("link", { name: /open grocery list/i }).first().click();
  const firstCheck = page.getByRole("checkbox").first();
  await firstCheck.check();
  await expect(firstCheck).toBeChecked();

  await page.reload();
  await expect(page.getByRole("checkbox").first()).toBeChecked();

  await page.getByRole("button", { name: /confirm shopping done/i }).click();
  await page.getByRole("button", { name: /confirm spent/i }).click();
  await expect(page.getByText(/shopping confirmed and recorded/i)).toBeVisible();

  // Dashboard shows updated Spent on ledger
  await page.goto("/");
  await expect(page.getByRole("heading", { name: /monthly budget ledger/i })).toBeVisible();
  await expect(page.getByText(/spent ₹[1-9]/i).first()).toBeVisible();
});
