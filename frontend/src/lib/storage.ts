const TOKEN_KEY = "imp_access_token";
const HOUSEHOLD_KEY = "imp_active_household_id";
const ONBOARDING_STEP_PREFIX = "imp_onboarding_step:";
const GROCERY_TICKS_PREFIX = "imp_grocery_ticks:";

let memoryToken: string | null = null;

export function getActiveToken(): string | null {
  if (memoryToken !== null) {
    return memoryToken;
  }
  try {
    const stored = window.localStorage.getItem(TOKEN_KEY);
    memoryToken = stored;
    return stored;
  } catch {
    return null;
  }
}

export function setStoredToken(token: string): void {
  memoryToken = token;
  try {
    window.localStorage.setItem(TOKEN_KEY, token);
  } catch {
    // Ignore private-browsing storage restrictions; memoryToken stays active for session
  }
}

export function clearStoredToken(): void {
  memoryToken = null;
  try {
    window.localStorage.removeItem(TOKEN_KEY);
  } catch {
    // Ignore storage error
  }
}

export function getStoredHouseholdId(): number | null {
  try {
    const raw = window.localStorage.getItem(HOUSEHOLD_KEY);
    if (!raw) return null;
    const parsed = Number(raw);
    return Number.isFinite(parsed) && parsed > 0 ? parsed : null;
  } catch {
    return null;
  }
}

export function setStoredHouseholdId(id: number): void {
  try {
    window.localStorage.setItem(HOUSEHOLD_KEY, String(id));
  } catch {
    // Ignore storage error
  }
}

export function clearStoredHouseholdId(): void {
  try {
    window.localStorage.removeItem(HOUSEHOLD_KEY);
  } catch {
    // Ignore storage error
  }
}

export function getOnboardingStep(userId: number): number {
  try {
    const raw = window.localStorage.getItem(`${ONBOARDING_STEP_PREFIX}${userId}`);
    const parsed = raw ? Number(raw) : 0;
    return Number.isInteger(parsed) && parsed >= 0 ? parsed : 0;
  } catch {
    return 0;
  }
}

export function setOnboardingStep(userId: number, step: number): void {
  try {
    window.localStorage.setItem(`${ONBOARDING_STEP_PREFIX}${userId}`, String(step));
  } catch {
    // Ignore storage error
  }
}

export function getGroceryTicks(planId: number): Record<string, boolean> {
  try {
    const raw = window.localStorage.getItem(`${GROCERY_TICKS_PREFIX}${planId}`);
    if (!raw) return {};
    return JSON.parse(raw) as Record<string, boolean>;
  } catch {
    return {};
  }
}

export function setGroceryTick(planId: number, ingredientId: number, checked: boolean): Record<string, boolean> {
  const current = getGroceryTicks(planId);
  const next = { ...current, [String(ingredientId)]: checked };
  try {
    window.localStorage.setItem(`${GROCERY_TICKS_PREFIX}${planId}`, JSON.stringify(next));
  } catch {
    // Ignore storage error
  }
  return next;
}

