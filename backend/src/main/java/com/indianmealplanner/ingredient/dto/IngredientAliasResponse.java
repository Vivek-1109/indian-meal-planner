package com.indianmealplanner.ingredient.dto;

/**
 * Alias attached to a canonical ingredient.
 */
public record IngredientAliasResponse(
        String alias,
        String language) {
}

