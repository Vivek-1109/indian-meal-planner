package com.indianmealplanner.recipe.service;

import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Derives ingredient categories and allergen tags directly from recipe ingredients without hardcoded diet rules.
 */
@Service
public class RecipeDietService {

    public RecipeDietMetadata summarize(Recipe recipe, List<RecipeIngredient> lines) {
        List<IngredientCategory> categories = lines.stream()
                .map(l -> l.getIngredient().getCategory())
                .distinct()
                .sorted()
                .toList();

        List<String> allergens = lines.stream()
                .flatMap(l -> l.getIngredient().getAllergenTags().stream())
                .distinct()
                .sorted()
                .toList();

        return new RecipeDietMetadata(
                categories,
                allergens,
                recipe.isAllergenDataComplete());
    }

    public record RecipeDietMetadata(
            List<IngredientCategory> ingredientCategories,
            List<String> allergenTags,
            boolean allergenDataComplete) {
    }
}

