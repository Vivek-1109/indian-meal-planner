package com.indianmealplanner.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.nutrition.model.IngredientNutrition;
import com.indianmealplanner.nutrition.model.NutrientDefinition;
import com.indianmealplanner.nutrition.model.NutritionBasis;
import com.indianmealplanner.nutrition.model.NutritionValueType;
import com.indianmealplanner.nutrition.repository.IngredientNutritionRepository;
import com.indianmealplanner.nutrition.service.NutritionImporter;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import com.indianmealplanner.recipe.service.RecipeNutritionService;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RecipeNutritionServiceTest {

    @Mock
    private IngredientNutritionRepository nutritionRepository;

    private RecipeNutritionService service;

    @BeforeEach
    void setUp() {
        service = new RecipeNutritionService(nutritionRepository);
    }

    @Test
    void computesPerServingNutritionWithEdibleYieldAndWarnsBelow90PctCoverage() throws Exception {
        Ingredient onion = createIngredient(1L, "onion", IngredientCategory.VEGETABLE, (short) 90);
        Ingredient spice = createIngredient(2L, "cumin seeds", IngredientCategory.SPICE_HERB, (short) 100);

        Recipe recipe = new Recipe(
                "onion-tadka",
                "Onion Tadka",
                null,
                RecipeRole.SIDE,
                List.of(MealType.LUNCH),
                "North Indian",
                null,
                5,
                10,
                new BigDecimal("2"),
                (short) 2,
                List.of(),
                List.of(),
                false,
                false,
                true,
                true,
                true,
                null,
                "fixture");

        // 200g onion (covered, 90% yield -> 180g total -> 90g/serving) + 40g cumin (uncovered)
        // Coverage = 200 / 240 = 83.3% (< 90% warning!)
        List<RecipeIngredient> lines = List.of(
                new RecipeIngredient(recipe, onion, new BigDecimal("200"), new BigDecimal("200"), "g", ScalingType.LINEAR, false, ""),
                new RecipeIngredient(recipe, spice, new BigDecimal("40"), new BigDecimal("40"), "g", ScalingType.SUBLINEAR, false, ""));

        NutrientDefinition kcal = createNutrient("ENERGY_KCAL", "Energy", "kcal");
        IngredientNutrition ifct = new IngredientNutrition(
                onion, kcal, new BigDecimal("50.0000"), NutritionBasis.RAW_EDIBLE,
                NutritionImporter.SOURCE_IFCT_2017, "D001", NutritionValueType.MEASURED);
        IngredientNutrition usda = new IngredientNutrition(
                onion, kcal, new BigDecimal("40.0000"), NutritionBasis.RAW_EDIBLE,
                "USDA_FDC", "fdc:1", NutritionValueType.MEASURED);

        when(nutritionRepository.findAllByIngredientIdInAndBasisWithNutrient(
                anyCollection(), eq(NutritionBasis.RAW_EDIBLE)))
                .thenReturn(List.of(usda, ifct));

        RecipeNutritionService.RecipeNutritionSummary summary = service.computePerServing(recipe, lines);

        assertThat(summary.basisNote()).contains("before cooking losses");
        assertThat(summary.coveragePct()).isEqualByComparingTo(new BigDecimal("83.3"));
        assertThat(summary.warning()).contains("< 90%").contains("cumin seeds");
        assertThat(summary.missingNutritionIngredients()).containsExactly("cumin seeds");
        // Prefers IFCT (50 kcal/100g) * 90g edible per serving = 45.00 kcal
        assertThat(summary.perServingNutrients()).hasSize(1);
        assertThat(summary.perServingNutrients().get(0).perServingAmount())
                .isEqualByComparingTo(new BigDecimal("45.00"));
    }

    private static Ingredient createIngredient(
            Long id, String name, IngredientCategory cat, short yieldPct) throws Exception {
        Ingredient ing = new Ingredient(
                name, cat, BaseUnit.GRAM, null, yieldPct, false, false, null, List.of(), true);
        Field idField = Ingredient.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(ing, id);
        return ing;
    }

    private static NutrientDefinition createNutrient(String code, String name, String unit) throws Exception {
        var ctor = NutrientDefinition.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        NutrientDefinition def = ctor.newInstance();
        setField(def, "code", code);
        setField(def, "name", name);
        setField(def, "unit", unit);
        return def;
    }

    private static void setField(Object target, String name, Object val) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, val);
    }
}

