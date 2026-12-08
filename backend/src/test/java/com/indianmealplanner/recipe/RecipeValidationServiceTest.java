package com.indianmealplanner.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import com.indianmealplanner.recipe.service.RecipeValidationService;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecipeValidationServiceTest {

    private final RecipeValidationService service = new RecipeValidationService();

    @Test
    void defaultsOilSaltAndSpicesToSublinearUnlessOverridden() {
        Ingredient oil = ingredient("mustard oil", IngredientCategory.OIL_FAT);
        Ingredient cumin = ingredient("cumin seeds", IngredientCategory.SPICE_HERB);
        Ingredient salt = ingredient("iodized salt", IngredientCategory.SWEETENER_CONDIMENT);
        Ingredient potato = ingredient("potato", IngredientCategory.VEGETABLE);

        assertThat(service.resolveScalingType(oil, null)).isEqualTo(ScalingType.SUBLINEAR);
        assertThat(service.resolveScalingType(cumin, null)).isEqualTo(ScalingType.SUBLINEAR);
        assertThat(service.resolveScalingType(salt, null)).isEqualTo(ScalingType.SUBLINEAR);
        assertThat(service.resolveScalingType(potato, null)).isEqualTo(ScalingType.LINEAR);

        // Explicit author override takes precedence
        assertThat(service.resolveScalingType(oil, ScalingType.LINEAR)).isEqualTo(ScalingType.LINEAR);
        assertThat(service.resolveScalingType(potato, ScalingType.SUBLINEAR)).isEqualTo(ScalingType.SUBLINEAR);
    }

    @Test
    void enforcesWeightBoundsAndAllergenCompletenessForPublishing() {
        assertThat(service.evaluatePublishability(RecipeRole.SABZI, new BigDecimal("220"), true).published())
                .isTrue();
        assertThat(service.evaluatePublishability(RecipeRole.SIDE, new BigDecimal("85"), true).published())
                .isTrue();

        var tooLightMain = service.evaluatePublishability(RecipeRole.DAL_OR_PROTEIN, new BigDecimal("110"), true);
        assertThat(tooLightMain.published()).isFalse();
        assertThat(tooLightMain.unpublishedReason()).contains("outside expected range");

        var tooHeavySide = service.evaluatePublishability(RecipeRole.SNACK, new BigDecimal("450"), true);
        assertThat(tooHeavySide.published()).isFalse();
        assertThat(tooHeavySide.unpublishedReason()).contains("outside expected range");

        var incompleteAllergen = service.evaluatePublishability(RecipeRole.SABZI, new BigDecimal("250"), false);
        assertThat(incompleteAllergen.published()).isFalse();
        assertThat(incompleteAllergen.unpublishedReason()).contains("Incomplete allergen data");
    }

    private static Ingredient ingredient(String name, IngredientCategory cat) {
        return new Ingredient(
                name, cat, BaseUnit.GRAM, null, (short) 100, true, false, null, List.of(), true);
    }
}

