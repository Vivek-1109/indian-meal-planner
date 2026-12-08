package com.indianmealplanner.recipe.dto;

import com.indianmealplanner.recipe.model.RecipeRole;

/**
 * Recommended companion recipe returned on recipe detail and pairings endpoints.
 */
public record RecipePairingResponse(
        Long recipeId,
        String slug,
        String name,
        RecipeRole role,
        String cuisine,
        short score,
        String note) {
}

