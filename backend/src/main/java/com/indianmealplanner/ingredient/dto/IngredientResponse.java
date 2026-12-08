package com.indianmealplanner.ingredient.dto;

import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import java.math.BigDecimal;
import java.util.List;

/**
 * Canonical ingredient search response including unit metadata, allergen completeness, and aliases.
 */
public record IngredientResponse(
        Long id,
        String name,
        IngredientCategory category,
        BaseUnit baseUnit,
        BigDecimal densityGPerMl,
        int edibleYieldPct,
        boolean staple,
        boolean perishable,
        Integer shelfLifeDays,
        List<String> allergenTags,
        boolean allergenDataComplete,
        List<IngredientAliasResponse> aliases) {
}

