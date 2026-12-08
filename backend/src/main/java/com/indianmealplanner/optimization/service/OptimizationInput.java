package com.indianmealplanner.optimization.service;

import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Self-contained integer-scaled optimization problem snapshot built after hard safety filtering.
 */
public record OptimizationInput(
        Long householdId,
        int windowDays,
        BigDecimal householdServings,
        List<SlotDayRole> slots,
        List<CandidateRecipe> candidates,
        List<IngredientSpec> ingredients,
        short maxRepeatsPerWindow,
        int dailyCookCapMin,
        long freshBudgetPaise,
        long staplesBudgetPaise,
        long totalBudgetPaise,
        int minDistinctRecipesPerRole,
        int minDistinctCuisines,
        Map<SlotKey, Long> greedyHintRecipeIds,
        Set<DayRoleKey> greedyLeftoverKeys) {

    public record SlotKey(int dayIndex, MealType slot, RecipeRole role) {
    }

    public record DayRoleKey(int dayIndex, RecipeRole role) {
    }

    public record SlotDayRole(
            int dayIndex,
            java.time.LocalDate date,
            MealType slot,
            RecipeRole role,
            boolean required) {
    }

    public record CandidateRecipe(
            Long recipeId,
            String slug,
            String name,
            RecipeRole role,
            Set<MealType> mealTypes,
            String cuisine,
            int cookMin,
            int score,
            boolean batchFriendly,
            boolean leftoverOk,
            int mealKcal,
            int mealProteinG,
            Map<Long, Integer> mealIngredientGrams,
            Map<Long, Integer> leftoverSavingGrams,
            Recipe recipeRef) {
    }

    public record PackageOption(
            int sizeG,
            int costPaise) {
    }

    public record IngredientSpec(
            Long ingredientId,
            String name,
            boolean staple,
            boolean perishable,
            int unitPaisePerKg,
            int alreadyHaveGrams,
            List<PackageOption> freshPackages) {
    }
}

