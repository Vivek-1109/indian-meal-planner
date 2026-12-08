package com.indianmealplanner.recipe.dto;

import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.math.BigDecimal;
import java.util.List;

/**
 * Summary item returned in paginated recipe search results.
 */
public record RecipeSummaryResponse(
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
        boolean batchFriendly,
        boolean leftoverOk,
        boolean allergenDataComplete) {
}

