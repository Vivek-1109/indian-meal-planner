package com.indianmealplanner.mealplan.dto;

import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.time.LocalDate;
import java.util.List;

/**
 * Safe rule-engine-approved swap alternatives with precomputed full-basket consumption and purchase cost deltas.
 */
public record SwapCandidatesResponse(
        Long planId,
        Long planItemId,
        LocalDate planDate,
        MealType slot,
        RecipeRole role,
        Long currentRecipeId,
        String currentRecipeName,
        long currentConsumptionCostPaise,
        long currentPurchaseCostPaise,
        List<SwapCandidateDto> candidates) {

    public record SwapCandidateDto(
            Long recipeId,
            String recipeSlug,
            String recipeName,
            String cuisine,
            int prepMin,
            int cookMin,
            short spiceLevel,
            boolean batchFriendly,
            boolean leftoverOk,
            boolean allergenDataComplete,
            int preferenceScore,
            long newConsumptionCostPaise,
            long costDeltaPaise,
            long newPurchaseCostPaise,
            long purchaseCostDeltaPaise,
            boolean withinBudget,
            long exceedsBudgetByPaise,
            boolean missingPrice) {
    }
}

