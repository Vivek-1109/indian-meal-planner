/**
 * Centralized UI copy in English (v1) structured for straightforward future localization.
 */
export const STRINGS = {
  appName: "ThaliBudget",
  tagline: "Budget-aware, diet-safe Indian household meal plans",

  nav: {
    home: "Home",
    generate: "Plan",
    currentPlan: "Meals",
    groceries: "Grocery",
    settings: "Settings",
    signOut: "Sign out",
    skipToContent: "Skip to main content",
  },

  disclaimers: {
    allergen:
      "Safety notice: allergen metadata may be incomplete for unverified foods. Always inspect packaged food labels before cooking.",
    priceEstimate:
      "All prices are estimates based on dated wholesale/retail observations and conservative category fallbacks.",
    rawNutrition:
      "Nutrition numbers are raw-ingredient estimates before cooking losses.",
    xssJwtTradeoff:
      "Session JWT is kept in memory and persisted in localStorage (no refresh token in v1).",
  },

  auth: {
    loginTitle: "Welcome back",
    loginSubtitle: "Sign in to manage your household budget and meal plan.",
    registerTitle: "Create your account",
    registerSubtitle: "Set up a student, roommate, or family meal budget in minutes.",
    emailLabel: "Email address",
    passwordLabel: "Password",
    fullNameLabel: "Full name",
    loginButton: "Sign in",
    registerButton: "Create account",
    needAccount: "New here? Create an account",
    haveAccount: "Already have an account? Sign in",
  },

  onboarding: {
    title: "Quick Household Setup",
    subtitle: "Each step saves automatically so you can resume anytime.",
    steps: {
      household: "1. Household",
      members: "2. Members",
      diet: "3. Diet & Allergies",
      preferences: "4. Cooking Prefs",
      budget: "5. Monthly Budget",
    },
    householdName: "Household name (e.g., BTM Hostel or Flat 3B)",
    cityLabel: "City / market region (for price selection)",
    addMemberButton: "Add member",
    nextStep: "Save & continue",
    prevStep: "Back",
    finishSetup: "Finish & go to dashboard",
  },

  dashboard: {
    title: "Monthly Budget Ledger",
    setBudgetCta: "Configure monthly budget",
    generatePlanCta: "Generate meal plan",
    spentLabel: "Spent",
    committedLabel: "Committed",
    remainingLabel: "Remaining",
    daysLeftLabel: "Days left",
    staplesShareLabel: "Staples bucket",
    freshShareLabel: "Fresh bucket",
    plansTitle: "Plans this month",
    noPlansEmpty: "No meal plans yet for this month. Generate your first budget-safe plan!",
  },

  generator: {
    title: "Generate Meal Plan",
    windowPresets: {
      this_week: "This week",
      next_7: "Next 7 days",
      rest_of_month: "Rest of month",
      custom: "Custom (1–31 days)",
    },
    startDate: "Start date",
    endDate: "End date",
    slotsLabel: "Meal slots to include",
    constraintsLabel: "Cooking & variety limits (optional)",
    likedCuisinesLabel: "Preferred cuisines (comma-separated)",
    maxSpiceLabel: "Max spice level (1–5)",
    maxCookMinLabel: "Max cooking time per dish (minutes)",
    maxRepeatsLabel: "Max repeats per window",
    alreadyHaveLabel: "Already have in kitchen (subtracted before buying)",
    alreadyHavePlaceholder: "Search ingredients (e.g. pyaz, atta, toor dal)...",
    advancedLabel: "Advanced solver settings",
    algorithmLabel: "Planning algorithm",
    windowPreviewTitle: "Prorated window budget allowance",
    freshAllowanceLabel: "Fresh produce budget for window",
    totalAllowanceLabel: "Total window budget",
    submitButton: "Generate meal plan",
  },

  plan: {
    saveButton: "Save plan & commit budget",
    savedBadge: "Saved",
    draftBadge: "Draft",
    shoppedBadge: "Shopped",
    leftoverBadge: "Leftover batch",
    viewGroceries: "Open grocery list",
    swapButton: "Swap",
    recipeDetailHint: "View recipe",
    budgetGaugeLabel: "Estimated consumption vs window budget",
    dailyEstPrefix: "Day est.",
    swapDialogTitle: "Choose a safe swap",
    confirmSwap: "Apply swap",
    cancel: "Cancel",
  },

  recipe: {
    ingredientsTitle: "Ingredients",
    stepsTitle: "Preparation steps",
    pairingsTitle: "Good pairings",
    costPerServing: "Estimated cost per serving",
    nutritionPerServing: "Nutrition per serving",
    incompleteAllergenWarn:
      "Incomplete allergen data: excluded when household members declare allergies.",
    lowNutritionWarn:
      "Low nutrition coverage: some ingredients lack raw-edible composition rows.",
  },

  grocery: {
    title: "Grocery List",
    freshTab: "Fresh produce & dairy",
    staplesTab: "Monthly staples",
    looseRoundingMarker: "Loose market increment assumed",
    excessPerishableMarker: "Buy pack exceeds needed quantity",
    consumptionTotal: "Est. consumption cost",
    purchaseTotal: "Est. trip purchase cost",
    confirmShoppingButton: "Confirm shopping done",
    confirmDialogTitle: "Confirm shopping & update ledger?",
    confirmDialogBody:
      "Moves committed budget to spent for this plan. Optionally enter actual receipt total below.",
    actualPaidLabel: "Actual amount paid (Rs, optional)",
    confirmAction: "Confirm spent",
    emptyTab: "No items in this category for this plan.",
  },

  infeasible: {
    title: "No budget-safe plan fit these limits",
    subtitle:
      "Nothing was silently guessed or relaxed—your diet rules and allergy protections stayed strictly enforced.",
    shortfallPrefix: "Estimated budget shortfall:",
    bindingTitle: "What blocked a valid plan",
    fixesTitle: "One-tap ways to fix it",
    openGeneratorWithFix: "Apply & edit in generator",
  },

  settings: {
    title: "Household & Ledger Settings",
    editHousehold: "Household details",
    manageMembers: "Members",
    editDiet: "Diet profiles & allergies",
    editBudget: "Monthly budget",
    deletePlanTitle: "Remove a draft or saved plan",
    forbiddenTitle: "Access denied (403)",
    forbiddenMessage:
      "You do not have permission to view or edit this household or meal plan.",
    backHome: "Return to my household",
  },

  common: {
    retry: "Retry",
    loading: "Loading...",
    save: "Save",
    delete: "Delete",
    unavailable: "Price unavailable",
    noData: "No price data",
  },
} as const;

