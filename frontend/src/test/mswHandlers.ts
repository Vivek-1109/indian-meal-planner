import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import type {
  AuthResponse,
  BudgetSummaryResponse,
  DietProfileResponse,
  GroceryListResponse,
  HouseholdDietResponse,
  HouseholdResponse,
  IngredientResponse,
  MealPlanResponse,
  MealPlanSummaryResponse,
  MonthlyBudgetResponse,
  RecipeDetailResponse,
  SwapCandidatesResponse,
  UserProfileResponse,
  WindowBudgetPreviewResponse,
} from "../api/types";
import { currentYearMonth } from "../lib/format";

export const mockUser: UserProfileResponse = {
  id: 1,
  email: "aarav@example.com",
  fullName: "Aarav Sharma",
  createdAt: "2026-12-01T08:00:00Z",
};

export const mockAuth: AuthResponse = {
  accessToken: "test-jwt-token",
  tokenType: "Bearer",
  expiresInSeconds: 86400,
  user: mockUser,
};

export const mockHousehold: HouseholdResponse = {
  id: 10,
  name: "BTM Hostel Room 4",
  location: "Bengaluru",
  ownerUserId: 1,
  createdAt: "2026-12-01T08:01:00Z",
  members: [
    {
      id: 100,
      householdId: 10,
      linkedUserId: 1,
      displayName: "Aarav Sharma",
      ageGroup: "ADULT",
      primary: true,
      createdAt: "2026-12-01T08:01:00Z",
    },
  ],
};

export const mockDietProfiles: DietProfileResponse[] = [
  {
    id: 1,
    code: "VEGETARIAN",
    name: "Vegetarian",
    description: "No meat, poultry, or fish",
    system: true,
    rules: [],
  },
  {
    id: 2,
    code: "EGGETARIAN",
    name: "Eggetarian",
    description: "Vegetarian plus eggs",
    system: true,
    rules: [],
  },
];

export const mockHouseholdDiet: HouseholdDietResponse = {
  householdId: 10,
  members: [
    {
      memberId: 100,
      displayName: "Aarav Sharma",
      dietProfileCodes: ["VEGETARIAN"],
      exclusions: [],
      allergenTags: ["peanut"],
    },
  ],
  preferences: {
    likedCuisines: ["north_indian"],
    maxSpice: 3,
    maxCookMin: 40,
    equipment: ["pan", "pressure_cooker"],
    plannedSlots: ["BREAKFAST", "LUNCH", "DINNER"],
    maxRepeatsPerWindow: 3,
  },
};

export const mockBudgetSummary: BudgetSummaryResponse = {
  id: 50,
  householdId: 10,
  month: `${currentYearMonth()}-01`,
  yearMonth: currentYearMonth(),
  totalPaise: 600_000,
  staplesSharePct: 30,
  monthlyFreshAllocationPaise: 420_000,
  monthlyStaplesAllocationPaise: 180_000,
  spentPaise: 120_000,
  committedPaise: 90_000,
  remainingPaise: 390_000,
  freshSpentPaise: 80_000,
  freshCommittedPaise: 60_000,
  remainingFreshPaise: 280_000,
  staplesSpentPaise: 40_000,
  staplesCommittedPaise: 30_000,
  remainingStaplesPaise: 110_000,
  daysInMonth: 31,
  daysElapsed: 10,
  daysLeft: 21,
  dailyRemainingAllowancePaise: 18_571,
};

export const mockWindowPreview: WindowBudgetPreviewResponse = {
  householdId: 10,
  startDate: "2026-12-08",
  endDate: "2026-12-14",
  windowDays: 7,
  freshBudgetPaise: 95_000,
  staplesBudgetPaise: 40_500,
  totalBudgetPaise: 135_500,
};

export const mockIngredients: IngredientResponse[] = [
  {
    id: 201,
    name: "Onion (Pyaz)",
    category: "VEGETABLE",
    baseUnit: "GRAM",
    staple: false,
    perishable: true,
    allergenDataComplete: true,
    allergenTags: [],
    aliases: [{ alias: "pyaz", language: "hi" }],
  },
  {
    id: 202,
    name: "Toor Dal",
    category: "PULSE_DAL",
    baseUnit: "GRAM",
    staple: true,
    perishable: false,
    allergenDataComplete: true,
    allergenTags: [],
    aliases: [{ alias: "arhar dal", language: "hi" }],
  },
];

export const mockMealPlanSummaries: MealPlanSummaryResponse[] = [
  {
    id: 700,
    householdId: 10,
    startDate: "2026-12-08",
    endDate: "2026-12-14",
    status: "DRAFT",
    algorithmVersion: "cpsat-v1",
    windowBudgetPaise: 135_500,
    freshBudgetPaise: 95_000,
    estConsumptionCostPaise: 118_000,
    freshConsumptionCostPaise: 82_000,
    staplesConsumptionCostPaise: 36_000,
    purchaseCostPaise: 142_000,
    createdAt: "2026-12-08T10:00:00Z",
  },
];

export const mockFeasiblePlan: MealPlanResponse = {
  id: 700,
  householdId: 10,
  startDate: "2026-12-08",
  endDate: "2026-12-14",
  status: "DRAFT",
  algorithmVersion: "cpsat-v1",
  algorithmUsed: "OPTIMIZED",
  solverStatus: "OPTIMAL",
  runtimeMs: 42,
  windowBudgetPaise: 135_500,
  freshBudgetPaise: 95_000,
  estConsumptionCostPaise: 118_000,
  freshConsumptionCostPaise: 82_000,
  staplesConsumptionCostPaise: 36_000,
  purchaseCostPaise: 142_000,
  estConsumptionCostRangeLowPaise: 109_000,
  estConsumptionCostRangeHighPaise: 129_000,
  anyMissingPrice: false,
  dailyCosts: [
    {
      planDate: "2026-12-08",
      estConsumptionCostPaise: 18_500,
      costRangeLowPaise: 16_900,
      costRangeHighPaise: 20_400,
      anyMissingPrice: false,
    },
  ],
  items: [
    {
      id: 9001,
      planDate: "2026-12-08",
      slot: "BREAKFAST",
      role: "BREAKFAST_MAIN",
      recipeId: 301,
      recipeSlug: "kanda-poha",
      recipeName: "Kanda Poha",
      cuisine: "maharashtrian",
      servings: 1,
      leftover: false,
      cookMin: 15,
      spiceLevel: 2,
      allergenDataComplete: true,
    },
    {
      id: 9002,
      planDate: "2026-12-08",
      slot: "LUNCH",
      role: "DAL_OR_PROTEIN",
      recipeId: 302,
      recipeSlug: "dal-tadka",
      recipeName: "Dal Tadka",
      cuisine: "north_indian",
      servings: 1,
      leftover: false,
      cookMin: 25,
      spiceLevel: 2,
      allergenDataComplete: true,
    },
    {
      id: 9003,
      planDate: "2026-12-08",
      slot: "DINNER",
      role: "DAL_OR_PROTEIN",
      recipeId: 302,
      recipeSlug: "dal-tadka",
      recipeName: "Dal Tadka",
      cuisine: "north_indian",
      servings: 1,
      leftover: true,
      cookMin: 25,
      spiceLevel: 2,
      allergenDataComplete: true,
    },
  ],
  createdAt: "2026-12-08T10:00:00Z",
};

export const mockInfeasiblePlan: MealPlanResponse = {
  id: 701,
  householdId: 10,
  startDate: "2026-12-08",
  endDate: "2026-12-14",
  status: "INFEASIBLE",
  algorithmVersion: "cpsat-v1",
  algorithmUsed: "OPTIMIZED",
  solverStatus: "INFEASIBLE",
  windowBudgetPaise: 25_000,
  freshBudgetPaise: 17_500,
  infeasibility: {
    shortfallPaise: 32_000,
    shortfallRupees: 320,
    unfillableSlots: ["DINNER"],
    bindingConstraints: [
      "Fresh ingredient cost floor exceeds fresh window cap by Rs 320.",
      "Max repeats limit (2) tight for economical dals.",
    ],
    bottlenecks: [
      {
        role: "SABZI",
        eligibleCount: 2,
        topBottleneckCauses: ["maxCookMin=20"],
        suggestion: "Increase max cooking time to 45 min for more affordable sabzis.",
      },
    ],
    suggestedFixes: [
      "Increase monthly budget by Rs 1,400 or shorten planning window.",
      "Allow up to 5 repeats for economical staples.",
    ],
  },
  createdAt: "2026-12-08T10:05:00Z",
};

export const mockSwapCandidates: SwapCandidatesResponse = {
  planId: 700,
  planItemId: 9002,
  planDate: "2026-12-08",
  slot: "LUNCH",
  role: "DAL_OR_PROTEIN",
  currentRecipeId: 302,
  currentRecipeName: "Dal Tadka",
  currentConsumptionCostPaise: 118_000,
  currentPurchaseCostPaise: 142_000,
  candidates: [
    {
      recipeId: 305,
      recipeSlug: "moong-dal-fry",
      recipeName: "Moong Dal Fry",
      cuisine: "north_indian",
      prepMin: 10,
      cookMin: 20,
      spiceLevel: 2,
      batchFriendly: true,
      leftoverOk: true,
      allergenDataComplete: true,
      preferenceScore: 90,
      newConsumptionCostPaise: 112_500,
      costDeltaPaise: -5_500,
      newPurchaseCostPaise: 136_000,
      purchaseCostDeltaPaise: -6_000,
      withinBudget: true,
      exceedsBudgetByPaise: 0,
      missingPrice: false,
    },
  ],
};

export const mockGroceryList: GroceryListResponse = {
  planId: 700,
  freshConsumptionCostPaise: 82_000,
  staplesConsumptionCostPaise: 36_000,
  totalConsumptionCostPaise: 118_000,
  freshPurchaseCostPaise: 96_000,
  staplesPurchaseCostPaise: 46_000,
  totalPurchaseCostPaise: 142_000,
  totalConsumptionRangeLowPaise: 109_000,
  totalConsumptionRangeHighPaise: 129_000,
  totalPurchaseRangeLowPaise: 132_000,
  totalPurchaseRangeHighPaise: 155_000,
  anyMissingPrice: true,
  freshItems: [
    {
      ingredientId: 201,
      ingredientName: "Onion (Pyaz)",
      qtyNeededG: 1200,
      alreadyHaveG: 200,
      qtyToBuyG: 1000,
      packages: 1,
      packageSizeG: 1000,
      purchaseCostPaise: 4_500,
      consumptionCostPaise: 4_500,
      priceRangeLowPurchasePaise: 4_000,
      priceRangeHighPurchasePaise: 5_200,
      priceSource: "GOVT_RETAIL",
      priceMissing: false,
      confidence: "HIGH",
      staple: false,
      looseAssumed: true,
      excessPerishableWarning: false,
    },
    {
      ingredientId: 299,
      ingredientName: "Fresh Curry Leaves (Kadi Patta)",
      qtyNeededG: 40,
      alreadyHaveG: 0,
      qtyToBuyG: 100,
      packages: 1,
      packageSizeG: 100,
      purchaseCostPaise: undefined,
      consumptionCostPaise: undefined,
      priceSource: undefined,
      priceMissing: true,
      confidence: "NONE",
      staple: false,
      looseAssumed: false,
      excessPerishableWarning: true,
    },
  ],
  stapleItems: [
    {
      ingredientId: 202,
      ingredientName: "Toor Dal",
      qtyNeededG: 800,
      alreadyHaveG: 0,
      qtyToBuyG: 1000,
      packages: 1,
      packageSizeG: 1000,
      purchaseCostPaise: 16_000,
      consumptionCostPaise: 12_800,
      priceRangeLowPurchasePaise: 14_800,
      priceRangeHighPurchasePaise: 17_500,
      priceSource: "GOVT_RETAIL",
      priceMissing: false,
      confidence: "HIGH",
      staple: true,
      looseAssumed: false,
      excessPerishableWarning: false,
    },
  ],
};

export const mockRecipeDetail: RecipeDetailResponse = {
  id: 302,
  slug: "dal-tadka",
  name: "Dal Tadka",
  description: "Classic homestyle yellow lentil tempering with cumin and garlic.",
  role: "DAL_OR_PROTEIN",
  mealTypes: ["LUNCH", "DINNER"],
  cuisine: "north_indian",
  prepMin: 10,
  cookMin: 25,
  totalMin: 35,
  baseServings: 2,
  spiceLevel: 2,
  methods: ["boil", "temper"],
  equipment: ["pressure_cooker", "pan"],
  batchFriendly: true,
  leftoverOk: true,
  ingredients: [
    {
      ingredientId: 202,
      ingredientName: "Toor Dal",
      qtyG: 120,
      originalQty: 0.5,
      originalUnit: "cup",
      scalingType: "LINEAR",
      optional: false,
      prepNote: "rinsed",
    },
  ],
  steps: [
    { stepNo: 1, instruction: "Pressure cook rinsed dal with turmeric until soft." },
    { stepNo: 2, instruction: "Prepare cumin-garlic tadka in ghee or oil and pour over dal." },
  ],
  nutrition: {
    coveragePct: 92,
    basisNote: "Raw-ingredient nutrition estimates before cooking losses.",
    perServingNutrients: [
      { code: "ENERC_KCAL", name: "Energy", unit: "kcal", perServingAmount: 245 },
      { code: "PROCNT", name: "Protein", unit: "g", perServingAmount: 14.2 },
    ],
  },
  cost: {
    asOfDate: "2026-12-08",
    estimatedCostPaise: 2_600,
    rangeLowPaise: 2_300,
    rangeHighPaise: 3_000,
    weakestConfidence: "HIGH",
    missingPriceIngredients: [],
  },
  dietInfo: {
    ingredientCategories: ["PULSE_DAL", "OIL_FAT", "SPICE_HERB"],
    allergenTags: [],
    allergenDataComplete: false,
  },
  pairings: [
    {
      recipeId: 303,
      slug: "jeera-rice",
      name: "Jeera Rice",
      role: "STAPLE",
      cuisine: "north_indian",
      score: 95,
    },
  ],
};

export function createDefaultHandlers() {
  return [
    http.post("/api/v1/auth/login", () => HttpResponse.json(mockAuth)),
    http.post("/api/v1/auth/register", () => HttpResponse.json(mockAuth, { status: 201 })),
    http.get("/api/v1/users/me", () => HttpResponse.json(mockUser)),
    http.get("/api/v1/households", () => HttpResponse.json([mockHousehold])),
    http.post("/api/v1/households", () => HttpResponse.json(mockHousehold, { status: 201 })),
    http.put("/api/v1/households/:id", () => HttpResponse.json(mockHousehold)),
    http.get("/api/v1/households/:id/members", () =>
      HttpResponse.json(mockHousehold.members ?? []),
    ),
    http.get("/api/v1/diet-profiles", () => HttpResponse.json(mockDietProfiles)),
    http.get("/api/v1/households/:id/diet", () => HttpResponse.json(mockHouseholdDiet)),
    http.put("/api/v1/households/:id/diet", () => HttpResponse.json(mockHouseholdDiet)),
    http.get("/api/v1/budgets/:yearMonth/summary", () =>
      HttpResponse.json(mockBudgetSummary),
    ),
    http.put("/api/v1/budgets/:yearMonth", () => {
      const resp: MonthlyBudgetResponse = {
        id: 50,
        householdId: 10,
        month: `${currentYearMonth()}-01`,
        totalPaise: 600_000,
        staplesSharePct: 30,
        monthlyFreshAllocationPaise: 420_000,
        monthlyStaplesAllocationPaise: 180_000,
        spentPaise: 120_000,
        committedPaise: 90_000,
        remainingPaise: 390_000,
        remainingFreshPaise: 280_000,
        remainingStaplesPaise: 110_000,
      };
      return HttpResponse.json(resp);
    }),
    http.get("/api/v1/budgets/window-preview", () =>
      HttpResponse.json(mockWindowPreview),
    ),
    http.get("/api/v1/ingredients", () => HttpResponse.json(mockIngredients)),
    http.get("/api/v1/meal-plans", () => HttpResponse.json(mockMealPlanSummaries)),
    http.post("/api/v1/meal-plans/generate", () => HttpResponse.json(mockFeasiblePlan)),
    http.get("/api/v1/meal-plans/:id", ({ params }) =>
      HttpResponse.json(params.id === "701" ? mockInfeasiblePlan : mockFeasiblePlan),
    ),
    http.post("/api/v1/meal-plans/:id/save", () =>
      HttpResponse.json({ ...mockFeasiblePlan, status: "SAVED" }),
    ),
    http.delete("/api/v1/meal-plans/:id", () => new HttpResponse(null, { status: 204 })),
    http.get("/api/v1/meal-plans/:id/items/:itemId/swap-candidates", () =>
      HttpResponse.json(mockSwapCandidates),
    ),
    http.post("/api/v1/meal-plans/:id/swap", () =>
      HttpResponse.json({
        ...mockFeasiblePlan,
        estConsumptionCostPaise: 112_500,
        items: (mockFeasiblePlan.items ?? []).map((it) =>
          it.id === 9002
            ? { ...it, recipeId: 305, recipeName: "Moong Dal Fry", recipeSlug: "moong-dal-fry" }
            : it,
        ),
      }),
    ),
    http.get("/api/v1/meal-plans/:id/grocery-list", () =>
      HttpResponse.json(mockGroceryList),
    ),
    http.post("/api/v1/meal-plans/:id/confirm-shopping", () =>
      HttpResponse.json({ ...mockFeasiblePlan, status: "CONFIRMED_SHOPPED" }),
    ),
    http.get("/api/v1/recipes/:id", () => HttpResponse.json(mockRecipeDetail)),
  ];
}

export const server = setupServer(...createDefaultHandlers());

