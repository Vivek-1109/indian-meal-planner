package com.indianmealplanner.mealplan.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Request payload to swap a single meal plan item for an alternative eligible recipe.
 */
public record SwapMealRequest(
        @NotNull(message = "planItemId is required")
        Long planItemId,
        Long preferredRecipeId) {
}

