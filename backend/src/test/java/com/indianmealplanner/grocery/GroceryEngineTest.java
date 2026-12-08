package com.indianmealplanner.grocery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.grocery.service.GroceryEngine;
import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.model.LocationMatchScope;
import com.indianmealplanner.pricing.model.PlanningPriceSource;
import com.indianmealplanner.pricing.model.PriceConfidence;
import com.indianmealplanner.pricing.model.PriceObservation;
import com.indianmealplanner.pricing.model.PriceSourceType;
import com.indianmealplanner.pricing.repository.PriceObservationRepository;
import com.indianmealplanner.pricing.service.PriceService;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GroceryEngineTest {

    private static final LocalDate AS_OF = LocalDate.of(2026, 12, 7);

    @Mock private PriceService priceService;
    @Mock private PriceObservationRepository observationRepository;

    private GroceryEngine groceryEngine;
    private ImportRun run;

    @BeforeEach
    void setUp() {
        PlanningProperties props = new PlanningProperties(
                "greedy-v1", 0.70, 35, 250, 500, 250, 15, 3,
                Map.of(MemberAgeGroup.ADULT, BigDecimal.ONE),
                new PlanningProperties.ScoringWeights(30, 20, 20, 15, 15, 8));
        groceryEngine = new GroceryEngine(priceService, observationRepository, props);
        run = new ImportRun("test", "test", Instant.now());
    }

    @Test
    void handCalculatedPlan1SingleAdultWithManualPackLooseIncrementAndAlreadyHave() throws Exception {
        // Plan 1: 1 adult (servings = 1.00) on a base_servings=2 recipe:
        // - toor dal (staple, LINEAR): 200g / 2 = 100g needed; alreadyHave = 20g => net 80g; MANUAL 500g pack => 1 pack (500g)
        //   Price: Rs 150/kg (15,000 paise/kg) => consumption = 1,200p, purchase = 7,500p
        // - onion (fresh, perishable, LINEAR): 200g / 2 = 100g needed; GOVT_RETAIL only => loose 250g increment => 250g to buy
        //   excess = 250 - 100 = 150g (>= 2x needed) => excessPerishableWarning = true
        //   Price: Rs 40/kg (4,000 paise/kg) => consumption = 400p, purchase = 1,000p
        // - oil (staple, SUBLINEAR 0.70): 20g * (0.5 ^ 0.70 = 0.615572) = 12.311g; MANUAL 1000g pack => 1 pack (1000g)
        //   Price: Rs 200/kg (20,000 paise/kg) => consumption = round(12.311 * 20) = 246p, purchase = 20,000p
        Ingredient dal = ingredient(1L, "toor dal", IngredientCategory.PULSE_DAL, true, false);
        Ingredient onion = ingredient(2L, "onion", IngredientCategory.VEGETABLE, false, true);
        Ingredient oil = ingredient(3L, "mustard oil", IngredientCategory.OIL_FAT, true, false);

        Recipe r = recipe(10L, "dal-fry", new BigDecimal("2"));
        List<RecipeIngredient> lines = List.of(
                line(r, dal, "200", ScalingType.LINEAR),
                line(r, onion, "200", ScalingType.LINEAR),
                line(r, oil, "20", ScalingType.SUBLINEAR));

        stubPrice(dal, 15_000, PriceSourceType.MANUAL, 500);
        stubPrice(onion, 4_000, PriceSourceType.GOVT_RETAIL, 1_000);
        stubPrice(oil, 20_000, PriceSourceType.MANUAL, 1_000);

        GroceryEngine.GroceryPlanResult result = groceryEngine.computeGroceryList(
                List.of(new GroceryEngine.PlannedRecipeServings(r, BigDecimal.ONE, lines)),
                Map.of(1L, new BigDecimal("20")),
                null, AS_OF, new LinkedHashMap<>());

        assertThat(result.freshConsumptionCostPaise()).isEqualTo(400L);
        assertThat(result.staplesConsumptionCostPaise()).isEqualTo(1_446L);
        assertThat(result.totalConsumptionCostPaise()).isEqualTo(1_846L);
        assertThat(result.freshPurchaseCostPaise()).isEqualTo(1_000L);
        assertThat(result.staplesPurchaseCostPaise()).isEqualTo(27_500L);

        GroceryEngine.GroceryLine onionLine = result.lines().stream()
                .filter(l -> l.ingredientId().equals(2L)).findFirst().orElseThrow();
        assertThat(onionLine.looseAssumed()).isTrue();
        assertThat(onionLine.packageSizeG()).isEqualTo(250);
        assertThat(onionLine.excessPerishableWarning()).isTrue();

        GroceryEngine.GroceryLine oilLine = result.lines().stream()
                .filter(l -> l.ingredientId().equals(3L)).findFirst().orElseThrow();
        assertThat(oilLine.qtyNeededG()).isEqualByComparingTo(new BigDecimal("12.311"));
    }

    @Test
    void handCalculatedPlan2FamilyScalingAndZeroPurchaseWhenCoveredByPantry() throws Exception {
        // Plan 2: couple + 1 child (servings = 2.60) over 2 meals of same recipe (base_servings = 2.00):
        // - paneer (fresh, perishable, LINEAR): 2 * 200g * (2.6/2) = 520g needed; MANUAL 200g pack => 3 packs (600g)
        //   Price: Rs 450/kg (45,000 paise/kg) => consumption = 520 * 45 = 23,400p, purchase = 600 * 45 = 27,000p
        // - potato (fresh, LINEAR): 2 * 300g * 1.3 = 780g needed; alreadyHave = 1000g => net 0 => 0 packages, 0p!
        Ingredient paneer = ingredient(4L, "paneer", IngredientCategory.DAIRY, false, true);
        Ingredient potato = ingredient(5L, "potato", IngredientCategory.VEGETABLE, false, true);

        Recipe r = recipe(11L, "paneer-bhurji", new BigDecimal("2"));
        List<RecipeIngredient> lines = List.of(
                line(r, paneer, "200", ScalingType.LINEAR),
                line(r, potato, "300", ScalingType.LINEAR));

        stubPrice(paneer, 45_000, PriceSourceType.MANUAL, 200);
        stubPrice(potato, 3_600, PriceSourceType.MANUAL, 1_000);

        BigDecimal servings = new BigDecimal("2.60");
        GroceryEngine.GroceryPlanResult result = groceryEngine.computeGroceryList(
                List.of(
                        new GroceryEngine.PlannedRecipeServings(r, servings, lines),
                        new GroceryEngine.PlannedRecipeServings(r, servings, lines)),
                Map.of(5L, new BigDecimal("1000")),
                null, AS_OF, new LinkedHashMap<>());

        assertThat(result.freshConsumptionCostPaise()).isEqualTo(23_400L);
        assertThat(result.freshPurchaseCostPaise()).isEqualTo(27_000L);

        GroceryEngine.GroceryLine potatoLine = result.lines().stream()
                .filter(l -> l.ingredientId().equals(5L)).findFirst().orElseThrow();
        assertThat(potatoLine.qtyNeededG()).isEqualByComparingTo(new BigDecimal("780.000"));
        assertThat(potatoLine.packages()).isZero();
        assertThat(potatoLine.purchaseCostPaise()).isZero();
    }

    @Test
    void handCalculatedPlan3MissingPriceUsesConservativeHighRangeAndFlagsConfidenceNone() throws Exception {
        // Plan 3: 1 adult (servings = 2.00 = base_servings):
        // - exotic herb (fresh, no price observations, category fallback range 4000..6000 paise/kg)
        //   needed = 125g -> loose 250g increment -> 1 pack (250g)
        //   conservative unit price = 6000 paise/kg => consumption = 750p, purchase = 1500p, confidence = NONE
        Ingredient herb = ingredient(6L, "methi", IngredientCategory.VEGETABLE, false, true);
        Recipe r = recipe(12L, "methi-sabzi", new BigDecimal("2"));
        List<RecipeIngredient> lines = List.of(line(r, herb, "125", ScalingType.LINEAR));

        when(observationRepository.findAllForIngredientUpTo(6L, AS_OF)).thenReturn(List.of());
        when(priceService.getPlanningPrice(6L, null, AS_OF)).thenReturn(new PlanningPriceResponse(
                6L, "methi", null, null, AS_OF,
                null, 4_000, 6_000,
                PlanningPriceSource.CATEGORY_MEDIAN_FALLBACK, LocationMatchScope.CATEGORY_FALLBACK,
                null, null, PriceConfidence.NONE, true, true, "fallback"));

        GroceryEngine.GroceryPlanResult result = groceryEngine.computeGroceryList(
                List.of(new GroceryEngine.PlannedRecipeServings(r, new BigDecimal("2"), lines)),
                Map.of(), null, AS_OF, new LinkedHashMap<>());

        assertThat(result.hasMissingPrices()).isTrue();
        assertThat(result.freshConsumptionCostPaise()).isEqualTo(750L);
        assertThat(result.freshPurchaseCostPaise()).isEqualTo(1_500L);
        assertThat(result.lines().get(0).confidence()).isEqualTo(PriceConfidence.NONE);
    }

    private void stubPrice(Ingredient ing, int paisePerKg, PriceSourceType src, int pkgQtyG) {
        when(observationRepository.findAllForIngredientUpTo(eq(ing.getId()), eq(AS_OF)))
                .thenReturn(List.of(new PriceObservation(
                        ing, null, pkgQtyG, (paisePerKg * pkgQtyG) / 1000, paisePerKg,
                        src, AS_OF.minusDays(2), "ref", null, true, run)));
        when(priceService.getPlanningPrice(eq(ing.getId()), any(), eq(AS_OF)))
                .thenReturn(new PlanningPriceResponse(
                        ing.getId(), ing.getName(), null, null, AS_OF,
                        paisePerKg, paisePerKg, paisePerKg,
                        src == PriceSourceType.MANUAL ? PlanningPriceSource.MANUAL : PlanningPriceSource.GOVT_RETAIL,
                        LocationMatchScope.NATIONAL, AS_OF.minusDays(2), 2L, PriceConfidence.HIGH,
                        false, false, null));
    }

    private static RecipeIngredient line(Recipe r, Ingredient i, String grams, ScalingType scaling) {
        return new RecipeIngredient(r, i, new BigDecimal(grams), new BigDecimal(grams), "g", scaling, false, "");
    }

    private static Ingredient ingredient(
            Long id, String name, IngredientCategory cat, boolean staple, boolean perishable) throws Exception {
        Ingredient ing = new Ingredient(
                name, cat, BaseUnit.GRAM, null, (short) 100, staple, perishable, 5, List.of(), true);
        Field f = Ingredient.class.getDeclaredField("id");
        f.setAccessible(true);
        f.set(ing, id);
        return ing;
    }

    private static Recipe recipe(Long id, String slug, BigDecimal servings) throws Exception {
        Recipe r = new Recipe(
                slug, slug, null, RecipeRole.SABZI, List.of(MealType.LUNCH), "North Indian", null,
                10, 15, servings, (short) 2, List.of("saute"), List.of("pan"),
                false, false, true, true, true, null, "fixture");
        Field f = Recipe.class.getDeclaredField("id");
        f.setAccessible(true);
        f.set(r, id);
        return r;
    }
}

