package com.indianmealplanner.recipe.dto;

import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import com.indianmealplanner.recipe.service.RecipeCostService;
import com.indianmealplanner.recipe.service.RecipeDietService;
import com.indianmealplanner.recipe.service.RecipeNutritionService;
import java.math.BigDecimal;
import java.util.List;

/**
 * Full published recipe detail response including steps, derived raw nutrition, cost range, diet metadata, and pairings.
 */
public record RecipeDetailResponse(
        Long id,
        String slug,
        String name,
        String description,
        RecipeRole role,
        List<MealType> mealTypes,
        String cuisine,
        String region,
        int prepMin,
        int cookMin,
        int totalMin,
        BigDecimal baseServings,
        short spiceLevel,
        List<String> methods,
        List<String> equipment,
        boolean batchFriendly,
        boolean leftoverOk,
        String sourceNote,
        List<IngredientLineResponse> ingredients,
        List<StepResponse> steps,
        RecipeNutritionService.RecipeNutritionSummary nutrition,
        RecipeCostService.RecipeCostSummary cost,
        RecipeDietService.RecipeDietMetadata dietInfo,
        List<RecipePairingResponse> pairings,
        List<String> warnings) {

    public record IngredientLineResponse(
            Long ingredientId,
            String ingredientName,
            BigDecimal qtyG,
            BigDecimal originalQty,
            String originalUnit,
            ScalingType scalingType,
            boolean optional,
            String prepNote) {
    }

    public record StepResponse(int stepNo, String instruction) {
    }
}
