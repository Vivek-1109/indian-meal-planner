package com.indianmealplanner.optimization;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.indianmealplanner.mealplan.service.GreedyPlanner;
import com.indianmealplanner.optimization.config.OptimizationProperties;
import com.indianmealplanner.optimization.service.OptimizationInput;
import com.indianmealplanner.optimization.service.OptimizationInput.CandidateRecipe;
import com.indianmealplanner.optimization.service.OptimizationInput.DayRoleKey;
import com.indianmealplanner.optimization.service.OptimizationInput.IngredientSpec;
import com.indianmealplanner.optimization.service.OptimizationInput.PackageOption;
import com.indianmealplanner.optimization.service.OptimizationInput.SlotDayRole;
import com.indianmealplanner.optimization.service.OptimizationInput.SlotKey;
import com.indianmealplanner.optimization.service.OrToolsStartupSelfTest;
import com.indianmealplanner.optimization.service.PlanModelBuilder;
import com.indianmealplanner.optimization.service.PlanModelBuilder.BuiltModel;
import com.indianmealplanner.optimization.service.PlanModelBuilder.ModelBuildOptions;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PlanModelBuilderAndSolverTest {

    private PlanModelBuilder builder;
    private OptimizationProperties props;

    @BeforeEach
    void setUp() {
        builder = new PlanModelBuilder();
        props = OptimizationProperties.defaults();
    }

    @Test
    void startupSelfTestSolvesTinyModelOptimally() {
        OrToolsStartupSelfTest selfTest = new OrToolsStartupSelfTest();
        assertThat(selfTest.verifyTinyModel()).isEqualTo(22L);
    }

    @Test
    void handSolvedTinyModelPicksOptimalCheapVarietyWithinBudget() throws Exception {
        // 2 days, LUNCH SABZI only (no consecutive same recipe allowed).
        // Candidates:
        // - r1 (paneer, score 95): 200g paneer @ 45,000 p/kg, pack 200g (Rs 90/pack)
        // - r2 (aloo,   score 75): 200g potato @ 4,000 p/kg,  pack 500g (Rs 20/pack)
        // - r3 (lauki,  score 72): 200g lauki  @ 5,000 p/kg,  pack 500g (Rs 25/pack)
        // Fresh budget = 5,000p (Rs 50): paneer alone costs Rs 90 -> infeasible, only aloo + lauki fits (20 + 25 = Rs 45).
        LocalDate d0 = LocalDate.of(2026, 12, 1);
        List<SlotDayRole> slots = List.of(
                new SlotDayRole(0, d0, MealType.LUNCH, RecipeRole.SABZI, true),
                new SlotDayRole(1, d0.plusDays(1), MealType.LUNCH, RecipeRole.SABZI, true));

        List<CandidateRecipe> candidates = List.of(
                cand(1L, "paneer", RecipeRole.SABZI, Set.of(MealType.LUNCH), "North Indian",
                        20, 95, false, false, Map.of(101L, 200), Map.of()),
                cand(2L, "aloo", RecipeRole.SABZI, Set.of(MealType.LUNCH), "North Indian",
                        15, 75, false, false, Map.of(102L, 200), Map.of()),
                cand(3L, "lauki", RecipeRole.SABZI, Set.of(MealType.LUNCH), "Gujarati",
                        15, 72, false, false, Map.of(103L, 200), Map.of()));

        List<IngredientSpec> ingredients = List.of(
                freshIng(101L, "paneer", 45_000, 0, List.of(new PackageOption(200, 9_000))),
                freshIng(102L, "potato", 4_000, 0, List.of(new PackageOption(500, 2_000))),
                freshIng(103L, "lauki", 5_000, 0, List.of(new PackageOption(500, 2_500))));

        OptimizationInput input = new OptimizationInput(
                1L, 2, BigDecimal.ONE, slots, candidates, ingredients,
                (short) 2, 0, 5_000L, 5_000L, 10_000L, 2, 2, Map.of(), Set.of());

        BuiltModel built = builder.buildModel(input, props, ModelBuildOptions.strict());
        CpSolver solver = singleWorkerSolver(42);
        CpSolverStatus status = solver.solve(built.model());

        assertThat(status).isEqualTo(CpSolverStatus.OPTIMAL);
        List<GreedyPlanner.PlannedSlotEntry> solution = builder.extractEntries(built, solver, BigDecimal.ONE);
        assertThat(solution).hasSize(2);
        assertThat(solution.stream().map(e -> e.recipe().getId()))
                .containsExactlyInAnyOrder(2L, 3L);
        assertThat(solver.value(built.freshPurchaseCostVar())).isEqualTo(4_500L);
    }

    @Test
    void roundsPackagesAcrossWholeBasketRatherThanPerMeal() throws Exception {
        // Explicit basket package-rounding verification:
        // Three meals across 1 day using onion (200g + 100g + 150g = 450g total).
        // Package size = 500g @ 2,000 paise (Rs 20).
        // Separate per-meal rounding would buy 3 packs (1,500g = 6,000p); basket optimization buys ONLY 1 pack (500g = 2,000p)!
        LocalDate d0 = LocalDate.of(2026, 12, 1);
        List<SlotDayRole> slots = List.of(
                new SlotDayRole(0, d0, MealType.BREAKFAST, RecipeRole.BREAKFAST_MAIN, true),
                new SlotDayRole(0, d0, MealType.LUNCH, RecipeRole.SABZI, true),
                new SlotDayRole(0, d0, MealType.DINNER, RecipeRole.DAL_OR_PROTEIN, true));

        List<CandidateRecipe> candidates = List.of(
                cand(10L, "poha-200g-onion", RecipeRole.BREAKFAST_MAIN, Set.of(MealType.BREAKFAST), "West",
                        15, 80, false, false, Map.of(201L, 200), Map.of()),
                cand(11L, "bhindi-100g-onion", RecipeRole.SABZI, Set.of(MealType.LUNCH), "North",
                        20, 80, false, false, Map.of(201L, 100), Map.of()),
                cand(12L, "dal-150g-onion", RecipeRole.DAL_OR_PROTEIN, Set.of(MealType.DINNER), "North",
                        20, 80, false, false, Map.of(201L, 150), Map.of()));

        List<IngredientSpec> ingredients = List.of(
                freshIng(201L, "onion", 4_000, 0, List.of(new PackageOption(500, 2_000))));

        OptimizationInput input = new OptimizationInput(
                1L, 1, BigDecimal.ONE, slots, candidates, ingredients,
                (short) 3, 0, 2_500L, 2_500L, 5_000L, 1, 1, Map.of(), Set.of());

        BuiltModel built = builder.buildModel(input, props, ModelBuildOptions.strict());
        CpSolver solver = singleWorkerSolver(42);
        CpSolverStatus status = solver.solve(built.model());

        assertThat(status).isEqualTo(CpSolverStatus.OPTIMAL);
        assertThat(solver.value(built.needVarsByIngredientId().get(201L))).isEqualTo(450L);
        assertThat(solver.value(built.freshPurchaseCostVar())).isEqualTo(2_000L);
    }

    @Test
    void multiPackageAndAlreadyHavePantrySelectCheapestCombination() throws Exception {
        // Onion has 250g pack @ 1,500p and 1,000g pack @ 4,000p.
        // Meal needs 900g total, alreadyHave = 100g -> net = 800g.
        // Cheapest cover >= 800g: 1 x 1000g (4,000p) vs 4 x 250g (6,000p).
        LocalDate d0 = LocalDate.of(2026, 12, 1);
        List<SlotDayRole> slots = List.of(
                new SlotDayRole(0, d0, MealType.LUNCH, RecipeRole.SABZI, true));

        List<CandidateRecipe> candidates = List.of(
                cand(1L, "heavy-onion", RecipeRole.SABZI, Set.of(MealType.LUNCH), "North",
                        20, 85, false, false, Map.of(201L, 900), Map.of()));

        List<IngredientSpec> ingredients = List.of(
                freshIng(201L, "onion", 4_000, 100,
                        List.of(new PackageOption(250, 1_500), new PackageOption(1_000, 4_000))));

        OptimizationInput input = new OptimizationInput(
                1L, 1, BigDecimal.ONE, slots, candidates, ingredients,
                (short) 2, 0, 5_000L, 5_000L, 10_000L, 1, 1, Map.of(), Set.of());

        BuiltModel built = builder.buildModel(input, props, ModelBuildOptions.strict());
        CpSolver solver = singleWorkerSolver(42);
        assertThat(solver.solve(built.model())).isEqualTo(CpSolverStatus.OPTIMAL);
        assertThat(solver.value(built.freshPurchaseCostVar())).isEqualTo(4_000L);
    }

    @Test
    void handlesBatchLeftoverCookTimeRepeatCountAndSublinearSaving() throws Exception {
        // 1 day with LUNCH DAL and DINNER DAL, dailyCookCap = 25 min.
        // Batch dal cookMin = 20 min; leftover saves dinner 20 min (total cook time = 20 <= 25!),
        // counts as 1 cook towards maxRepeats = 1, and saves 4g sublinear oil (10 + 10 - 4 = 16g).
        LocalDate d0 = LocalDate.of(2026, 12, 1);
        List<SlotDayRole> slots = List.of(
                new SlotDayRole(0, d0, MealType.LUNCH, RecipeRole.DAL_OR_PROTEIN, true),
                new SlotDayRole(0, d0, MealType.DINNER, RecipeRole.DAL_OR_PROTEIN, true));

        List<CandidateRecipe> candidates = List.of(
                cand(1L, "batch-dal", RecipeRole.DAL_OR_PROTEIN, Set.of(MealType.LUNCH, MealType.DINNER),
                        "Gujarati", 20, 85, true, true,
                        Map.of(301L, 100, 302L, 10), Map.of(302L, 4)));

        List<IngredientSpec> ingredients = List.of(
                stapleIng(301L, "moong dal", 14_000, 0),
                stapleIng(302L, "oil", 20_000, 0));

        OptimizationInput input = new OptimizationInput(
                1L, 1, BigDecimal.ONE, slots, candidates, ingredients,
                (short) 1, 25, 5_000L, 5_000L, 10_000L, 1, 1, Map.of(), Set.of());

        BuiltModel built = builder.buildModel(input, props, ModelBuildOptions.strict());
        CpSolver solver = singleWorkerSolver(42);
        assertThat(solver.solve(built.model())).isEqualTo(CpSolverStatus.OPTIMAL);

        List<GreedyPlanner.PlannedSlotEntry> entries = builder.extractEntries(built, solver, BigDecimal.ONE);
        assertThat(entries).hasSize(2);
        assertThat(entries.get(0).leftover()).isFalse();
        assertThat(entries.get(1).leftover()).isTrue();
        assertThat(solver.value(built.needVarsByIngredientId().get(301L))).isEqualTo(200L);
        assertThat(solver.value(built.needVarsByIngredientId().get(302L))).isEqualTo(16L);
    }

    @Test
    void optimizerAchievesAtLeastGreedyObjectiveAndBeatsGreedyWhenSharedPackagesLowerCost() throws Exception {
        // Greedy chooses highest-score recipe each slot independently:
        // Day 0 -> paneer (score 88, 250g paneer pack Rs 90)
        // Day 1 -> mushroom (score 87, 250g mushroom pack Rs 80)
        // Total purchase = Rs 170!
        // Shared-ingredient option: potato-peas & aloo-gobhi (score 84/83) both share one 1000g potato bag Rs 35 + 500g tomato Rs 25 = Rs 60!
        // With freshBudget = 12_000p (Rs 120), Greedy's purchase pattern wastes extra packages (or within budget, CP-SAT beats greedy objective).
        LocalDate d0 = LocalDate.of(2026, 12, 1);
        List<SlotDayRole> slots = List.of(
                new SlotDayRole(0, d0, MealType.LUNCH, RecipeRole.SABZI, true),
                new SlotDayRole(1, d0.plusDays(1), MealType.LUNCH, RecipeRole.SABZI, true));

        List<CandidateRecipe> candidates = List.of(
                cand(1L, "paneer-sabzi", RecipeRole.SABZI, Set.of(MealType.LUNCH), "North",
                        20, 88, false, false, Map.of(101L, 150), Map.of()),
                cand(2L, "mushroom-sabzi", RecipeRole.SABZI, Set.of(MealType.LUNCH), "Mughlai",
                        20, 87, false, false, Map.of(102L, 150), Map.of()),
                cand(3L, "aloo-gobi", RecipeRole.SABZI, Set.of(MealType.LUNCH), "North",
                        20, 84, false, false, Map.of(103L, 250), Map.of()),
                cand(4L, "jeera-aloo", RecipeRole.SABZI, Set.of(MealType.LUNCH), "Punjabi",
                        15, 83, false, false, Map.of(103L, 250), Map.of()));

        List<IngredientSpec> ingredients = List.of(
                freshIng(101L, "paneer", 30_000, 0, List.of(new PackageOption(200, 9_000))),
                freshIng(102L, "mushroom", 30_000, 0, List.of(new PackageOption(200, 8_000))),
                freshIng(103L, "potato", 3_500, 0, List.of(new PackageOption(1_000, 3_500))));

        // Simulate greedy baseline picking paneer (day 0) + mushroom (day 1)
        List<GreedyPlanner.PlannedSlotEntry> greedySelection = List.of(
                new GreedyPlanner.PlannedSlotEntry(d0, MealType.LUNCH, RecipeRole.SABZI,
                        candidates.get(0).recipeRef(), BigDecimal.ONE, false, true),
                new GreedyPlanner.PlannedSlotEntry(d0.plusDays(1), MealType.LUNCH, RecipeRole.SABZI,
                        candidates.get(1).recipeRef(), BigDecimal.ONE, false, true));
        Map<SlotKey, Long> greedyHint = Map.of(
                new SlotKey(0, MealType.LUNCH, RecipeRole.SABZI), 1L,
                new SlotKey(1, MealType.LUNCH, RecipeRole.SABZI), 2L);

        OptimizationInput input = new OptimizationInput(
                1L, 2, BigDecimal.ONE, slots, candidates, ingredients,
                (short) 2, 0, 20_000L, 10_000L, 30_000L, 2, 2, greedyHint, Set.of());

        long greedyObjective = builder.computeSelectionObjective(input, greedySelection, props);

        BuiltModel built = builder.buildModel(input, props, ModelBuildOptions.strict());
        CpSolver solver = singleWorkerSolver(42);
        assertThat(solver.solve(built.model())).isEqualTo(CpSolverStatus.OPTIMAL);
        List<GreedyPlanner.PlannedSlotEntry> optSelection = builder.extractEntries(built, solver, BigDecimal.ONE);
        long optObjective = Math.round(solver.objectiveValue());

        assertThat(optObjective).isGreaterThan(greedyObjective);
        assertThat(builder.computeSelectionObjective(input, optSelection, props)).isEqualTo(optObjective);
        assertThat(solver.value(built.freshPurchaseCostVar())).isEqualTo(3_500L);
    }

    @Test
    void deterministicWithSingleWorkerAndFixedSeed() throws Exception {
        OptimizationInput input = buildThirtyOneDayInput(10);
        BuiltModel m1 = builder.buildModel(input, props, ModelBuildOptions.strict());
        BuiltModel m2 = builder.buildModel(input, props, ModelBuildOptions.strict());

        CpSolver s1 = singleWorkerSolver(42);
        CpSolver s2 = singleWorkerSolver(42);
        CpSolverStatus st1 = s1.solve(m1.model());
        CpSolverStatus st2 = s2.solve(m2.model());

        assertThat(st1).isEqualTo(st2);
        assertThat(Math.round(s1.objectiveValue())).isEqualTo(Math.round(s2.objectiveValue()));
        List<Long> picks1 = builder.extractEntries(m1, s1, BigDecimal.ONE).stream()
                .map(e -> e.recipe().getId()).toList();
        List<Long> picks2 = builder.extractEntries(m2, s2, BigDecimal.ONE).stream()
                .map(e -> e.recipe().getId()).toList();
        assertThat(picks1).containsExactlyElementsOf(picks2);
    }

    @Test
    void thirtyOneDayWindowSolvesWellUnderEightSecondBudget() throws Exception {
        OptimizationInput input = buildThirtyOneDayInput(30);
        long startNs = System.nanoTime();
        BuiltModel built = builder.buildModel(input, props, ModelBuildOptions.strict());
        CpSolver solver = singleWorkerSolver(42);
        // Reserve ~1.5s headroom so combined Java model build + C++ solve stays cleanly under 8s
        solver.getParameters().setMaxTimeInSeconds(6.0);
        CpSolverStatus status = solver.solve(built.model());
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;

        assertThat(status).isIn(CpSolverStatus.OPTIMAL, CpSolverStatus.FEASIBLE);
        assertThat(elapsedMs).isLessThan(8_000L);
        assertThat(builder.extractEntries(built, solver, BigDecimal.ONE)).hasSize(31 * 4);
    }

    private OptimizationInput buildThirtyOneDayInput(int recipesPerRole) throws Exception {
        LocalDate start = LocalDate.of(2026, 12, 1);
        List<SlotDayRole> slots = new ArrayList<>();
        for (int d = 0; d < 31; d++) {
            LocalDate date = start.plusDays(d);
            slots.add(new SlotDayRole(d, date, MealType.BREAKFAST, RecipeRole.BREAKFAST_MAIN, true));
            slots.add(new SlotDayRole(d, date, MealType.LUNCH, RecipeRole.STAPLE, true));
            slots.add(new SlotDayRole(d, date, MealType.LUNCH, RecipeRole.DAL_OR_PROTEIN, true));
            slots.add(new SlotDayRole(d, date, MealType.DINNER, RecipeRole.SABZI, true));
        }

        List<IngredientSpec> ingredients = List.of(
                stapleIng(1L, "atta", 4_500, 0),
                stapleIng(2L, "dal", 14_000, 0),
                freshIng(3L, "onion", 4_000, 0, List.of(new PackageOption(1_000, 4_000))),
                freshIng(4L, "tomato", 4_500, 0, List.of(new PackageOption(1_000, 4_500))),
                freshIng(5L, "potato", 3_500, 0, List.of(new PackageOption(1_000, 3_500))),
                freshIng(6L, "spinach", 10_000, 0, List.of(new PackageOption(250, 2_500))));

        List<CandidateRecipe> candidates = new ArrayList<>();
        long idSeq = 1;
        RecipeRole[] roles = {
            RecipeRole.BREAKFAST_MAIN, RecipeRole.STAPLE, RecipeRole.DAL_OR_PROTEIN, RecipeRole.SABZI
        };
        String[] cuisines = {"North Indian", "South Indian", "Gujarati", "Bengali", "Maharashtrian"};
        for (RecipeRole role : roles) {
            for (int k = 0; k < recipesPerRole; k++) {
                long freshIngId = 3L + (k % 4);
                long stapleIngId = (k % 2 == 0) ? 1L : 2L;
                candidates.add(cand(
                        idSeq++,
                        role.name().toLowerCase() + "-" + k,
                        role,
                        Set.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                        cuisines[k % cuisines.length],
                        15 + (k % 15),
                        65 + (k % 30),
                        role == RecipeRole.DAL_OR_PROTEIN,
                        role == RecipeRole.DAL_OR_PROTEIN,
                        Map.of(freshIngId, 100 + (k % 3) * 50, stapleIngId, 100),
                        Map.of()));
            }
        }

        return new OptimizationInput(
                1L, 31, BigDecimal.ONE, slots, candidates, ingredients,
                (short) 5, 0, 400_000L, 400_000L, 800_000L, 2, 2, Map.of(), Set.of());
    }

    private static CpSolver singleWorkerSolver(int seed) {
        CpSolver solver = new CpSolver();
        solver.getParameters().setNumWorkers(1);
        solver.getParameters().setRandomSeed(seed);
        solver.getParameters().setMaxTimeInSeconds(8.0);
        return solver;
    }

    private CandidateRecipe cand(
            Long id,
            String slug,
            RecipeRole role,
            Set<MealType> mealTypes,
            String cuisine,
            int cookMin,
            int score,
            boolean batchFriendly,
            boolean leftoverOk,
            Map<Long, Integer> grams,
            Map<Long, Integer> savings) throws Exception {
        Recipe ref = new Recipe(
                slug, slug, null, role, List.copyOf(mealTypes), cuisine, "India",
                5, cookMin, new BigDecimal("2"), (short) 2, List.of("saute"), List.of("pan"),
                batchFriendly, leftoverOk, true, true, true, null, "test");
        Field f = Recipe.class.getDeclaredField("id");
        f.setAccessible(true);
        f.set(ref, id);
        return new CandidateRecipe(
                id, slug, slug, role, mealTypes, cuisine, cookMin, score,
                batchFriendly, leftoverOk, 0, 0, grams, savings, ref);
    }

    private static IngredientSpec freshIng(
            Long id, String name, int perKg, int haveG, List<PackageOption> pkgs) {
        return new IngredientSpec(id, name, false, true, perKg, haveG, pkgs);
    }

    private static IngredientSpec stapleIng(Long id, String name, int perKg, int haveG) {
        return new IngredientSpec(id, name, true, false, perKg, haveG, List.of());
    }
}

