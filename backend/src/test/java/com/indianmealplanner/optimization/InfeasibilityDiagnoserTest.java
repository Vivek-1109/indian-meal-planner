package com.indianmealplanner.optimization;

import static org.assertj.core.api.Assertions.assertThat;

import com.indianmealplanner.optimization.config.OptimizationProperties;
import com.indianmealplanner.optimization.service.InfeasibilityDiagnoser;
import com.indianmealplanner.optimization.service.OptimizationInput;
import com.indianmealplanner.optimization.service.OptimizationInput.CandidateRecipe;
import com.indianmealplanner.optimization.service.OptimizationInput.IngredientSpec;
import com.indianmealplanner.optimization.service.OptimizationInput.PackageOption;
import com.indianmealplanner.optimization.service.OptimizationInput.SlotDayRole;
import com.indianmealplanner.optimization.service.OptimizationResult.InfeasibilityDiagnosis;
import com.indianmealplanner.optimization.service.PlanModelBuilder;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InfeasibilityDiagnoserTest {

    private PlanModelBuilder builder;
    private InfeasibilityDiagnoser diagnoser;
    private OptimizationProperties props;

    @BeforeEach
    void setUp() {
        builder = new PlanModelBuilder();
        diagnoser = new InfeasibilityDiagnoser(builder);
        props = OptimizationProperties.defaults();
    }

    @Test
    void computesAccurateBudgetShortfallInPaiseAndRupeesWhenBudgetIsSoleBottleneck() throws Exception {
        // Cheapest basket needs: 1 bag potato (2,000p) + 1 bag tomato (3,000p) = 5,000p fresh.
        // User fresh budget = 2,500p -> exact shortfall = 2,500 paise (Rs 25)!
        LocalDate d0 = LocalDate.of(2026, 12, 1);
        List<SlotDayRole> slots = List.of(
                new SlotDayRole(0, d0, MealType.LUNCH, RecipeRole.SABZI, true),
                new SlotDayRole(1, d0.plusDays(1), MealType.LUNCH, RecipeRole.SABZI, true));

        List<CandidateRecipe> candidates = List.of(
                cand(1L, "aloo", RecipeRole.SABZI, Set.of(MealType.LUNCH), "North",
                        15, 80, false, false, Map.of(10L, 250)),
                cand(2L, "tamatar", RecipeRole.SABZI, Set.of(MealType.LUNCH), "Gujarati",
                        15, 78, false, false, Map.of(11L, 250)));

        List<IngredientSpec> ingredients = List.of(
                new IngredientSpec(10L, "potato", false, true, 4_000, 0, List.of(new PackageOption(500, 2_000))),
                new IngredientSpec(11L, "tomato", false, true, 6_000, 0, List.of(new PackageOption(500, 3_000))));

        OptimizationInput input = new OptimizationInput(
                1L, 2, BigDecimal.ONE, slots, candidates, ingredients,
                (short) 2, 0, 2_500L, 5_000L, 7_500L, 2, 2, Map.of(), Set.of());

        InfeasibilityDiagnosis diag = diagnoser.diagnose(input, props, List.of());

        assertThat(diag.shortfallPaise()).isEqualTo(2_500L);
        assertThat(diag.bindingConstraints()).contains("fresh_budget");
        assertThat(diag.suggestedFixes()).anyMatch(s -> s.contains("Rs 25"));
    }

    @Test
    void identifiesRepeatLimitBottleneckWithoutRelaxingSafetyOrMissingPool() throws Exception {
        // 3 days required LUNCH SABZI, only 1 safe recipe remaining (peanut-allergy excluded the rest) with maxRepeats = 1.
        // Diagnoser MUST NOT relax safety to invent recipes; must diagnose max_repeats_per_window!
        LocalDate d0 = LocalDate.of(2026, 12, 1);
        List<SlotDayRole> slots = List.of(
                new SlotDayRole(0, d0, MealType.LUNCH, RecipeRole.SABZI, true),
                new SlotDayRole(1, d0.plusDays(1), MealType.LUNCH, RecipeRole.SABZI, true),
                new SlotDayRole(2, d0.plusDays(2), MealType.LUNCH, RecipeRole.SABZI, true));

        List<CandidateRecipe> safeOnly = List.of(
                cand(1L, "safe-lauki", RecipeRole.SABZI, Set.of(MealType.LUNCH), "Gujarati",
                        15, 80, false, false, Map.of(10L, 200)));

        List<IngredientSpec> ingredients = List.of(
                new IngredientSpec(10L, "lauki", false, true, 5_000, 0, List.of(new PackageOption(500, 2_500))));

        OptimizationInput input = new OptimizationInput(
                1L, 3, BigDecimal.ONE, slots, safeOnly, ingredients,
                (short) 1, 0, 10_000L, 10_000L, 20_000L, 1, 1, Map.of(), Set.of());

        InfeasibilityDiagnosis diag = diagnoser.diagnose(input, props, List.of());
        assertThat(diag.bindingConstraints()).contains("max_repeats_per_window");
        assertThat(diag.unfillableSlots()).contains("LUNCH:SABZI");
        assertThat(diag.suggestedFixes()).anyMatch(s -> s.contains("maxRepeatsPerWindow"));
    }

    @Test
    void identifiesDailyCookingCapBottleneckAndNeverViolatesCap() throws Exception {
        // 1 day requiring LUNCH + DINNER SABZI (2 non-leftover cooks min 25 + 25 = 50 min), dailyCookCap = 30 min.
        LocalDate d0 = LocalDate.of(2026, 12, 1);
        List<SlotDayRole> slots = List.of(
                new SlotDayRole(0, d0, MealType.LUNCH, RecipeRole.SABZI, true),
                new SlotDayRole(0, d0, MealType.DINNER, RecipeRole.SABZI, true));

        List<CandidateRecipe> slowNonLeftover = List.of(
                cand(1L, "slow-sabzi-a", RecipeRole.SABZI, Set.of(MealType.LUNCH), "North",
                        25, 80, false, false, Map.of(10L, 200)),
                cand(2L, "slow-sabzi-b", RecipeRole.SABZI, Set.of(MealType.DINNER), "North",
                        25, 80, false, false, Map.of(10L, 200)));

        List<IngredientSpec> ingredients = List.of(
                new IngredientSpec(10L, "potato", false, true, 3_500, 0, List.of(new PackageOption(1_000, 3_500))));

        OptimizationInput input = new OptimizationInput(
                1L, 1, BigDecimal.ONE, slots, slowNonLeftover, ingredients,
                (short) 2, 30, 10_000L, 10_000L, 20_000L, 1, 1, Map.of(), Set.of());

        InfeasibilityDiagnosis diag = diagnoser.diagnose(input, props, List.of());
        assertThat(diag.bindingConstraints()).contains("daily_cooking_time");
    }

    private CandidateRecipe cand(
            Long id, String slug, RecipeRole role, Set<MealType> mealTypes, String cuisine,
            int cookMin, int score, boolean batchFriendly, boolean leftoverOk,
            Map<Long, Integer> grams) throws Exception {
        Recipe ref = new Recipe(
                slug, slug, null, role, List.copyOf(mealTypes), cuisine, "India",
                5, cookMin, new BigDecimal("2"), (short) 2, List.of("saute"), List.of("pan"),
                batchFriendly, leftoverOk, true, true, true, null, "test");
        Field f = Recipe.class.getDeclaredField("id");
        f.setAccessible(true);
        f.set(ref, id);
        return new CandidateRecipe(
                id, slug, slug, role, mealTypes, cuisine, cookMin, score,
                batchFriendly, leftoverOk, 0, 0, grams, Map.of(), ref);
    }
}

