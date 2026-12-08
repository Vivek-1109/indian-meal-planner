package com.indianmealplanner.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.model.LocationMatchScope;
import com.indianmealplanner.pricing.model.PlanningPriceSource;
import com.indianmealplanner.pricing.model.PriceConfidence;
import com.indianmealplanner.pricing.service.PriceService;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import com.indianmealplanner.recipe.service.RecipeCostService;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RecipeCostServiceTest {

    private static final LocalDate AS_OF = LocalDate.of(2026, 12, 7);

    @Mock
    private PriceService priceService;

    private RecipeCostService service;

    @BeforeEach
    void setUp() {
        service = new RecipeCostService(priceService);
    }

    @Test
    void computesRangeAndWithholdsExactCostWhenAnyIngredientLacksPrice() throws Exception {
        Ingredient dal = createIngredient(1L, "toor dal", IngredientCategory.PULSE_DAL);
        Ingredient herb = createIngredient(2L, "fenugreek leaves", IngredientCategory.VEGETABLE);
        Recipe recipe = createRecipe("dal-methi", new BigDecimal("2"));

        List<RecipeIngredient> lines = List.of(
                new RecipeIngredient(recipe, dal, new BigDecimal("200"), new BigDecimal("200"), "g", ScalingType.LINEAR, false, ""),
                new RecipeIngredient(recipe, herb, new BigDecimal("100"), new BigDecimal("100"), "g", ScalingType.LINEAR, false, ""));

        when(priceService.getPlanningPrice(1L, null, AS_OF)).thenReturn(new PlanningPriceResponse(
                1L, "toor dal", null, null, AS_OF,
                15_000, 14_000, 16_000,
                PlanningPriceSource.GOVT_RETAIL, LocationMatchScope.NATIONAL,
                AS_OF.minusDays(3), 3L, PriceConfidence.HIGH, false, false, null));

        when(priceService.getPlanningPrice(2L, null, AS_OF)).thenReturn(new PlanningPriceResponse(
                2L, "fenugreek leaves", null, null, AS_OF,
                null, 3_000, 4_000,
                PlanningPriceSource.CATEGORY_MEDIAN_FALLBACK, LocationMatchScope.CATEGORY_FALLBACK,
                null, null, PriceConfidence.NONE, true, true, "fallback"));

        RecipeCostService.RecipeCostSummary summary = service.computePerServingCost(recipe, lines, null, AS_OF);

        assertThat(summary.estimatedCostPaise()).isNull();
        assertThat(summary.weakestConfidence()).isEqualTo(PriceConfidence.NONE);
        assertThat(summary.missingPriceIngredients()).containsExactly("fenugreek leaves");
        // 100g dal (1400..1600) + 50g herb fallback (150..200) = 1550..1800 paise
        assertThat(summary.rangeLowPaise()).isEqualTo(1_550);
        assertThat(summary.rangeHighPaise()).isEqualTo(1_800);
        assertThat(summary.warning()).contains("fenugreek leaves");
    }

    @Test
    void returnsExactCostAndWeakestConfidenceWhenAllPricesPresent() throws Exception {
        Ingredient dal = createIngredient(1L, "toor dal", IngredientCategory.PULSE_DAL);
        Ingredient onion = createIngredient(2L, "onion", IngredientCategory.VEGETABLE);
        Recipe recipe = createRecipe("dal-onion", new BigDecimal("2"));

        List<RecipeIngredient> lines = List.of(
                new RecipeIngredient(recipe, dal, new BigDecimal("200"), new BigDecimal("200"), "g", ScalingType.LINEAR, false, ""),
                new RecipeIngredient(recipe, onion, new BigDecimal("100"), new BigDecimal("100"), "g", ScalingType.LINEAR, false, ""));

        when(priceService.getPlanningPrice(1L, null, AS_OF)).thenReturn(new PlanningPriceResponse(
                1L, "toor dal", null, null, AS_OF,
                15_000, 14_000, 16_000,
                PlanningPriceSource.GOVT_RETAIL, LocationMatchScope.NATIONAL,
                AS_OF.minusDays(2), 2L, PriceConfidence.HIGH, false, false, null));

        when(priceService.getPlanningPrice(2L, null, AS_OF)).thenReturn(new PlanningPriceResponse(
                2L, "onion", null, null, AS_OF,
                4_000, 3_600, 4_400,
                PlanningPriceSource.MANDI_ADJUSTED, LocationMatchScope.STATE,
                AS_OF.minusDays(5), 5L, PriceConfidence.MEDIUM, false, false, null));

        RecipeCostService.RecipeCostSummary summary = service.computePerServingCost(recipe, lines, null, AS_OF);

        assertThat(summary.estimatedCostPaise()).isEqualTo(1_700);
        assertThat(summary.rangeLowPaise()).isEqualTo(1_580);
        assertThat(summary.rangeHighPaise()).isEqualTo(1_820);
        assertThat(summary.weakestConfidence()).isEqualTo(PriceConfidence.MEDIUM);
        assertThat(summary.missingPriceIngredients()).isEmpty();
        assertThat(summary.warning()).isNull();
    }

    private static Recipe createRecipe(String slug, BigDecimal servings) {
        return new Recipe(
                slug, slug, null, RecipeRole.DAL_OR_PROTEIN, List.of(MealType.LUNCH),
                "North Indian", null, 10, 20, servings, (short) 2,
                List.of(), List.of(), false, false, true, true, true, null, "fixture");
    }

    private static Ingredient createIngredient(Long id, String name, IngredientCategory cat) throws Exception {
        Ingredient ing = new Ingredient(
                name, cat, BaseUnit.GRAM, null, (short) 100, true, false, null, List.of(), true);
        Field idField = Ingredient.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(ing, id);
        return ing;
    }
}

