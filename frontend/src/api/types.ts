import type { components } from "./schema";

export type ApiProblemDetail = components["schemas"]["ApiProblemDetail"];
export type FieldValidationError = components["schemas"]["FieldValidationError"];
export type RegisterRequest = components["schemas"]["RegisterRequest"];
export type LoginRequest = components["schemas"]["LoginRequest"];
export type AuthResponse = components["schemas"]["AuthResponse"];
export type UserProfileResponse = components["schemas"]["UserProfileResponse"];

export type HouseholdResponse = components["schemas"]["HouseholdResponse"];
export type HouseholdMemberResponse = components["schemas"]["HouseholdMemberResponse"];
export type CreateHouseholdRequest = components["schemas"]["CreateHouseholdRequest"];
export type UpdateHouseholdRequest = components["schemas"]["UpdateHouseholdRequest"];
export type AddHouseholdMemberRequest = components["schemas"]["AddHouseholdMemberRequest"];
export type UpdateHouseholdMemberRequest = components["schemas"]["UpdateHouseholdMemberRequest"];

export type DietProfileResponse = components["schemas"]["DietProfileResponse"];
export type HouseholdDietResponse = components["schemas"]["HouseholdDietResponse"];
export type UpdateHouseholdDietRequest = components["schemas"]["UpdateHouseholdDietRequest"];
export type MemberDietInput = components["schemas"]["MemberDietInput"];
export type MemberExclusionInput = components["schemas"]["MemberExclusionInput"];
export type HouseholdPreferencesInput = components["schemas"]["HouseholdPreferencesInput"];

export type BudgetSummaryResponse = components["schemas"]["BudgetSummaryResponse"];
export type MonthlyBudgetResponse = components["schemas"]["MonthlyBudgetResponse"];
export type UpsertMonthlyBudgetRequest = components["schemas"]["UpsertMonthlyBudgetRequest"];
export type WindowBudgetPreviewResponse = components["schemas"]["WindowBudgetPreviewResponse"];

export type IngredientResponse = components["schemas"]["IngredientResponse"];
export type RecipeDetailResponse = components["schemas"]["RecipeDetailResponse"];
export type RecipeSummaryResponse = components["schemas"]["RecipeSummaryResponse"];

export type GenerateMealPlanRequest = components["schemas"]["GenerateMealPlanRequest"];
export type MealPlanResponse = components["schemas"]["MealPlanResponse"];
export type MealPlanSummaryResponse = components["schemas"]["MealPlanSummaryResponse"];
export type MealPlanItemDto = components["schemas"]["MealPlanItemDto"];
export type DailyCostDto = components["schemas"]["DailyCostDto"];
export type InfeasibilityReport = components["schemas"]["InfeasibilityReport"];
export type SwapCandidatesResponse = components["schemas"]["SwapCandidatesResponse"];
export type SwapCandidateDto = components["schemas"]["SwapCandidateDto"];
export type SwapMealRequest = components["schemas"]["SwapMealRequest"];
export type GroceryListResponse = components["schemas"]["GroceryListResponse"];
export type GroceryItemDto = components["schemas"]["GroceryItemDto"];
export type ConfirmShoppingRequest = components["schemas"]["ConfirmShoppingRequest"];

