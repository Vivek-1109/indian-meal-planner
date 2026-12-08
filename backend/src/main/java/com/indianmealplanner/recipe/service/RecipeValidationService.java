package com.indianmealplanner.recipe.service;

import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

/**
 * Enforces scaling defaults, per-serving weight sanity bounds, and publishability rules for recipes.
 */
@Service
public class RecipeValidationService {

    public static final BigDecimal MAIN_MIN_GRAMS_PER_SERVING = new BigDecimal("150");
    public static final BigDecimal MAIN_MAX_GRAMS_PER_SERVING = new BigDecimal("900");
    public static final BigDecimal SIDE_MIN_GRAMS_PER_SERVING = new BigDecimal("20");
    public static final BigDecimal SIDE_MAX_GRAMS_PER_SERVING = new BigDecimal("400");

    public ScalingType resolveScalingType(Ingredient ingredient, ScalingType explicitOverride) {
        if (explicitOverride != null) {
            return explicitOverride;
        }
        if (ingredient.getCategory() == IngredientCategory.OIL_FAT
                || ingredient.getCategory() == IngredientCategory.SPICE_HERB
                || ingredient.getName().toLowerCase(Locale.ROOT).contains("salt")) {
            return ScalingType.SUBLINEAR;
        }
        return ScalingType.LINEAR;
    }

    public PublishAssessment evaluatePublishability(
            RecipeRole role,
            BigDecimal perServingGrams,
            boolean allergenDataComplete) {
        List<String> reasons = new ArrayList<>();

        if (!allergenDataComplete) {
            reasons.add("Incomplete allergen data on one or more ingredients");
        }

        BigDecimal min = role.isMainRole() ? MAIN_MIN_GRAMS_PER_SERVING : SIDE_MIN_GRAMS_PER_SERVING;
        BigDecimal max = role.isMainRole() ? MAIN_MAX_GRAMS_PER_SERVING : SIDE_MAX_GRAMS_PER_SERVING;

        if (perServingGrams.compareTo(min) < 0 || perServingGrams.compareTo(max) > 0) {
            reasons.add("Per-serving weight %.1fg is outside expected range [%sg, %sg] for %s"
                    .formatted(perServingGrams, min.toPlainString(), max.toPlainString(), role));
        }

        if (reasons.isEmpty()) {
            return new PublishAssessment(true, null);
        }
        return new PublishAssessment(false, String.join("; ", reasons));
    }

    public record PublishAssessment(boolean published, String unpublishedReason) {
    }
}

