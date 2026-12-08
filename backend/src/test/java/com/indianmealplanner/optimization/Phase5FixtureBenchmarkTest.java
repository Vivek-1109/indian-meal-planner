package com.indianmealplanner.optimization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.dietary.model.DietProfile;
import com.indianmealplanner.dietary.model.DietRule;
import com.indianmealplanner.dietary.model.DietRuleType;
import com.indianmealplanner.dietary.model.ExclusionKind;
import com.indianmealplanner.dietary.model.HouseholdPreferences;
import com.indianmealplanner.dietary.model.MealTemplate;
import com.indianmealplanner.dietary.model.MemberAllergenTag;
import com.indianmealplanner.dietary.model.MemberDietAssignment;
import com.indianmealplanner.dietary.model.MemberExclusion;
import com.indianmealplanner.dietary.repository.DietRuleRepository;
import com.indianmealplanner.dietary.repository.HouseholdPreferencesRepository;
import com.indianmealplanner.dietary.repository.MealTemplateRepository;
import com.indianmealplanner.dietary.repository.MemberAllergenTagRepository;
import com.indianmealplanner.dietary.repository.MemberDietAssignmentRepository;
import com.indianmealplanner.dietary.repository.MemberExclusionRepository;
import com.indianmealplanner.dietary.service.PlanVerifier;
import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.grocery.service.GroceryEngine;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.household.service.HouseholdService;
import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientAlias;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.ingredient.service.IngredientQueryService;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.mealplan.model.MealPlanItem;
import com.indianmealplanner.mealplan.service.GreedyPlanner;
import com.indianmealplanner.mealplan.service.RecipeScorer;
import com.indianmealplanner.mealplan.service.ServingsCalculator;
import com.indianmealplanner.nutrition.repository.IngredientNutritionRepository;
import com.indianmealplanner.optimization.config.OptimizationProperties;
import com.indianmealplanner.optimization.model.PlanningAlgorithm;
import com.indianmealplanner.optimization.service.BenchmarkRunner;
import com.indianmealplanner.optimization.service.BenchmarkRunner.ComparisonRow;
import com.indianmealplanner.optimization.service.InfeasibilityDiagnoser;
import com.indianmealplanner.optimization.service.OptimizationResult;
import com.indianmealplanner.optimization.service.PlanModelBuilder;
import com.indianmealplanner.optimization.service.PlanSolver;
import com.indianmealplanner.pricing.model.PriceObservation;
import com.indianmealplanner.pricing.model.PriceSourceType;
import com.indianmealplanner.pricing.repository.LocationRepository;
import com.indianmealplanner.pricing.repository.PriceMarkupConfigRepository;
import com.indianmealplanner.pricing.repository.PriceObservationRepository;
import com.indianmealplanner.pricing.service.PriceService;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import com.indianmealplanner.recipe.repository.RecipeIngredientRepository;
import com.indianmealplanner.recipe.repository.RecipeRepository;
import com.indianmealplanner.recipe.service.RecipeJsonInput;
import com.indianmealplanner.recipe.service.RecipeNutritionService;
import com.indianmealplanner.recipe.service.RecipeValidationService;
import com.indianmealplanner.user.model.User;
import java.io.Reader;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;

/**
 * Benchmarks {@link GreedyPlanner} vs OR-Tools CP-SAT {@link PlanSolver} deterministically against the real Phase 4
 * fixture CSV/JSON dataset across all 20 scenarios and writes {@code docs/optimizer-comparison.md}.
 */
class Phase5FixtureBenchmarkTest {

    private static final Path DATA_DIR = Path.of("../data");
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/phase4");
    private static final Path REPORT_OUTPUT = Path.of("../docs/optimizer-comparison.md");
    private static final List<String> ALL_EQUIPMENT = List.of(
            "pan", "tawa", "pressure_cooker", "bowl", "mixer", "steamer");
    private static final LocalDate AS_OF = LocalDate.of(2026, 12, 7);

    @Test
    void runsTwentyFixtureScenariosComparingGreedyAndCpSatAndWritesReport() throws Exception {
        FixtureWorld world = FixtureWorld.load(DATA_DIR, FIXTURES);

        Long peanutId = world.ingredientByName.get("peanut").getId();
        Long paneerId = world.ingredientByName.get("paneer").getId();
        Long tomatoId = world.ingredientByName.get("tomato").getId();
        Long onionId = world.ingredientByName.get("onion").getId();

        List<MealType> stdSlots = List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER);
        LocalDate wStart = LocalDate.of(2026, 12, 1);
        LocalDate wEnd7 = LocalDate.of(2026, 12, 7);

        List<ComparisonRow> rows = new ArrayList<>();

        rows.add(runAndCheck(world, "01-single-student", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 700_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "02-couple", List.of(MemberAgeGroup.ADULT), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 1_400_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "03-family-4",
                List.of(MemberAgeGroup.ADULT, MemberAgeGroup.TEEN, MemberAgeGroup.CHILD),
                List.of("VEGETARIAN"), List.of(), List.of(), (short) 3, 35, ALL_EQUIPMENT, (short) 6,
                2_500_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "04-senior-mild", List.of(MemberAgeGroup.SENIOR), List.of("VEGETARIAN"),
                List.of(), List.of(), (short) 2, 30, ALL_EQUIPMENT, (short) 6, 1_400_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "05-vegan", List.of(), List.of("VEGAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 800_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "06-eggetarian", List.of(), List.of("EGGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 900_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "07-jain-strict", List.of(), List.of("JAIN_STRICT"), List.of(), List.of(),
                (short) 2, 30, ALL_EQUIPMENT, (short) 6, 900_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "08-jain-no-root", List.of(), List.of("JAIN_NO_ROOT_VEG"), List.of(), List.of(),
                (short) 2, 30, ALL_EQUIPMENT, (short) 6, 900_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "09-jain-no-onion-garlic", List.of(), List.of("JAIN_NO_ONION_GARLIC"),
                List.of(), List.of(), (short) 3, 30, ALL_EQUIPMENT, (short) 6, 900_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "10-peanut-allergy", List.of(), List.of("VEGETARIAN"),
                List.of(new ExclSpec(peanutId, ExclusionKind.ALLERGY)), List.of("peanut"),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 900_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "11-dairy-intolerance", List.of(), List.of("VEGETARIAN"),
                List.of(new ExclSpec(paneerId, ExclusionKind.INTOLERANCE)), List.of("dairy"),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 900_000L, wStart, wEnd7, stdSlots, Map.of(), true));
        rows.add(runMixedScenario(world));
        rows.add(runAndCheck(world, "13-tight-budget", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 10_000L, wStart, wEnd7, stdSlots, Map.of(), false));
        rows.add(runAndCheck(world, "14-tiny-pool", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 1, 900_000L, wStart, wEnd7, stdSlots, Map.of(), false));
        rows.add(runAndCheck(world, "15-1day", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 2, 700_000L, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 7),
                stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "16-14day", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 10, 800_000L, wStart, LocalDate.of(2026, 12, 14),
                stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "17-31day", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 35, 1_500_000L, wStart, LocalDate.of(2026, 12, 31),
                stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "18-cross-month", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 900_000L, LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 3),
                stdSlots, Map.of(), true));
        rows.add(runAndCheck(world, "19-limited-equipment", List.of(), List.of("NON_VEGETARIAN"), List.of(), List.of(),
                (short) 4, 35, List.of("pan", "bowl"), (short) 5, 900_000L, wStart, LocalDate.of(2026, 12, 4),
                List.of(MealType.BREAKFAST, MealType.LUNCH), Map.of(), true));
        rows.add(runAndCheck(world, "20-dislike-and-pantry", List.of(), List.of("VEGETARIAN"),
                List.of(new ExclSpec(tomatoId, ExclusionKind.DISLIKE)), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 800_000L, wStart, wEnd7, stdSlots,
                Map.of(onionId, new BigDecimal("500")), true));

        // Additional tight-but-feasible student Rs 5,000/month 7-day benchmark to observe package-consolidation savings
        rows.add(runAndCheck(world, "21-tight-rs5000-student-7d", List.of(), List.of("VEGETARIAN"),
                List.of(), List.of(), (short) 3, 30, ALL_EQUIPMENT, (short) 6, 500_000L,
                wStart, wEnd7, stdSlots, Map.of(), true));

        BenchmarkRunner.writeMarkdownReport(
                REPORT_OUTPUT,
                "Phase 4 test fixture catalog (`src/test/resources/fixtures/phase4/`: 18 published + 1 incomplete allergen-excluded recipe, verified manual prices)",
                rows);
        assertThat(Files.exists(REPORT_OUTPUT)).isTrue();
    }

    private ComparisonRow runAndCheck(
            FixtureWorld world,
            String name,
            List<MemberAgeGroup> extraMembers,
            List<String> profiles,
            List<ExclSpec> exclusions,
            List<String> allergenTags,
            short maxSpice,
            int maxCookMin,
            List<String> equipment,
            short maxRepeats,
            long monthlyBudgetPaise,
            LocalDate startDate,
            LocalDate endDate,
            List<MealType> slots,
            Map<Long, BigDecimal> alreadyHave,
            boolean expectFeasible) throws Exception {
        Household hh = world.registerHousehold(
                name, extraMembers, List.of(new MemberProfileSpec(profiles, exclusions, allergenTags)),
                List.of("North Indian", "Gujarati"), maxSpice, maxCookMin, equipment, slots, maxRepeats);

        BudgetLedgerService.WindowBudgetAllowance allowance = computeProratedAllowance(
                monthlyBudgetPaise, startDate, endDate);

        OptimizationResult greedy = world.planSolver.solve(
                hh, startDate, endDate, slots, null, alreadyHave, null, AS_OF, allowance, 42L,
                PlanningAlgorithm.GREEDY);
        OptimizationResult opt = world.planSolver.solve(
                hh, startDate, endDate, slots, null, alreadyHave, null, AS_OF, allowance, 42L,
                PlanningAlgorithm.OPTIMIZED);

        assertThat(opt.feasible()).as("Scenario %s opt feasible (diag=%s, bottlenecks=%s)",
                name, opt.diagnosis(), opt.diagnosis() != null ? opt.diagnosis().bindingConstraints() : "none")
                .isEqualTo(expectFeasible);

        if (expectFeasible) {
            List<MealPlanItem> optItems = opt.entries().stream()
                    .map(e -> new MealPlanItem(null, e.date(), e.slot(), e.role(), e.recipe(), e.servings(), e.leftover()))
                    .toList();
            PlanVerifier.VerificationResult v = world.planVerifier.verify(hh.getId(), optItems, null);
            assertThat(v.valid()).as("Scenario %s verifier violations: %s", name, v.violations()).isTrue();
            if (greedy.feasible()) {
                assertThat(opt.objectiveValue())
                        .as("Scenario %s: opt=%s vs greedy=%s", name, opt.objectiveValue(), greedy.objectiveValue())
                        .isGreaterThanOrEqualTo(greedy.objectiveValue() - 1e-6);
            }
        } else {
            assertThat(greedy.feasible()).as("Scenario %s greedy infeasible expected", name).isFalse();
            assertThat(opt.diagnosis()).isNotNull();
            assertThat(opt.diagnosis().suggestedFixes()).isNotEmpty();
        }

        int days = (int) (java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate) + 1L);
        return buildRow(name, days, greedy, opt);
    }

    private ComparisonRow runMixedScenario(FixtureWorld world) throws Exception {
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 5);
        List<MealType> slots = List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER);
        Household hh = world.registerHousehold(
                "12-mixed-jain-nonveg",
                List.of(MemberAgeGroup.ADULT),
                List.of(
                        new MemberProfileSpec(List.of("JAIN_STRICT"), List.of(), List.of()),
                        new MemberProfileSpec(List.of("NON_VEGETARIAN"), List.of(), List.of())),
                List.of("Gujarati"), (short) 3, 30, ALL_EQUIPMENT, slots, (short) 6);

        BudgetLedgerService.WindowBudgetAllowance allowance = computeProratedAllowance(1_400_000L, start, end);
        OptimizationResult greedy = world.planSolver.solve(
                hh, start, end, slots, null, Map.of(), null, AS_OF, allowance, 42L, PlanningAlgorithm.GREEDY);
        OptimizationResult opt = world.planSolver.solve(
                hh, start, end, slots, null, Map.of(), null, AS_OF, allowance, 42L, PlanningAlgorithm.OPTIMIZED);

        assertThat(opt.feasible()).isTrue();
        List<MealPlanItem> optItems = opt.entries().stream()
                .map(e -> new MealPlanItem(null, e.date(), e.slot(), e.role(), e.recipe(), e.servings(), e.leftover()))
                .toList();
        assertThat(world.planVerifier.verify(hh.getId(), optItems, null).valid()).isTrue();
        return buildRow("12-mixed-jain-nonveg", 5, greedy, opt);
    }

    private static ComparisonRow buildRow(
            String scenario, int days, OptimizationResult greedy, OptimizationResult opt) {
        return new ComparisonRow(
                scenario,
                days,
                greedy.feasible(),
                opt.feasible(),
                greedy.feasible() ? greedy.grocery().totalConsumptionCostPaise() : null,
                opt.feasible() ? opt.grocery().totalConsumptionCostPaise() : null,
                greedy.feasible() ? greedy.grocery().totalPurchaseCostPaise() : null,
                opt.feasible() ? opt.grocery().totalPurchaseCostPaise() : null,
                sumPref(greedy),
                sumPref(opt),
                greedy.feasible() ? (int) greedy.entries().stream().map(e -> e.recipe().getId()).distinct().count() : 0,
                opt.feasible() ? (int) opt.entries().stream().map(e -> e.recipe().getId()).distinct().count() : 0,
                countFresh(greedy),
                countFresh(opt),
                wasteGrams(greedy),
                wasteGrams(opt),
                greedy.runtimeMs(),
                opt.runtimeMs(),
                opt.solverStatus().name());
    }

    private static long sumPref(OptimizationResult res) {
        if (!res.feasible()) {
            return 0L;
        }
        return res.entries().stream().mapToLong(e -> res.recipeScores().getOrDefault(e.recipe().getId(), 0)).sum();
    }

    private static long countFresh(OptimizationResult res) {
        if (!res.feasible()) {
            return 0L;
        }
        return res.grocery().lines().stream().filter(l -> !l.staple() && l.qtyToBuyG() > 0).count();
    }

    private static long wasteGrams(OptimizationResult res) {
        if (!res.feasible()) {
            return 0L;
        }
        return res.grocery().lines().stream()
                .filter(l -> !l.staple() && l.qtyToBuyG() > 0)
                .mapToLong(l -> Math.max(0L, l.qtyToBuyG()
                        - l.qtyNeededG().subtract(l.alreadyHaveG()).max(BigDecimal.ZERO)
                                .setScale(0, RoundingMode.CEILING).longValue()))
                .sum();
    }

    private static BudgetLedgerService.WindowBudgetAllowance computeProratedAllowance(
            long monthlyPaise, LocalDate start, LocalDate end) {
        long days = java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1L;
        int monthLen = start.lengthOfMonth();
        long remDaysInMonth = Math.max(days, monthLen - start.getDayOfMonth() + 1L);
        long freshMonth = Math.round(monthlyPaise * 0.65);
        long staplesMonth = monthlyPaise - freshMonth;
        long freshWin = (freshMonth * days) / remDaysInMonth;
        long staplesWin = (staplesMonth * days) / remDaysInMonth;
        return new BudgetLedgerService.WindowBudgetAllowance(freshWin, freshWin + staplesWin, List.of());
    }

    private record ExclSpec(Long ingredientId, ExclusionKind kind) {
    }

    private record MemberProfileSpec(
            List<String> profiles,
            List<ExclSpec> exclusions,
            List<String> allergenTags) {
    }

    private static final class FixtureWorld {
        final Map<String, Ingredient> ingredientByName = new LinkedHashMap<>();
        final Map<Long, Ingredient> ingredientById = new LinkedHashMap<>();
        final Map<Long, List<PriceObservation>> obsByIngId = new HashMap<>();
        final Map<String, DietProfile> profileByCode = new LinkedHashMap<>();
        final Map<Long, List<DietRule>> rulesByProfileId = new HashMap<>();
        final List<Recipe> recipes = new ArrayList<>();
        final Map<Long, List<RecipeIngredient>> recipeLinesByRecipeId = new HashMap<>();
        final Map<MealType, List<MealTemplate>> templatesBySlot = new HashMap<>();
        final Map<Long, List<IngredientAlias>> aliasesByIngId = new HashMap<>();

        final Map<Long, List<HouseholdMember>> membersByHh = new HashMap<>();
        final Map<Long, HouseholdPreferences> prefsByHh = new HashMap<>();
        final Map<Long, List<MemberDietAssignment>> assignmentsByMember = new HashMap<>();
        final Map<Long, List<MemberExclusion>> exclusionsByMember = new HashMap<>();
        final Map<Long, List<MemberAllergenTag>> tagsByMember = new HashMap<>();

        final PlanVerifier planVerifier;
        final PlanSolver planSolver;
        final AtomicLong idSeq = new AtomicLong(1_000L);
        final User owner;

        private FixtureWorld(Path dataDir, Path fixturesDir) throws Exception {
            this.owner = new User("bench@example.com", "hash", "Bench Owner");
            setField(owner, "id", 1L);

            loadIngredients(fixturesDir.resolve("ingredients.csv"));
            loadAliases(fixturesDir.resolve("aliases.csv"));
            loadManualPrices(fixturesDir.resolve("manual_prices.csv"));
            loadDiet(dataDir.resolve("diet/diet_profiles.csv"), dataDir.resolve("diet/diet_rules.csv"));
            loadTemplates(dataDir.resolve("meal_templates.csv"));
            loadRecipes(fixturesDir.resolve("recipes"));

            HouseholdService hhService = mock(HouseholdService.class);
            HouseholdMemberRepository memberRepo = mock(HouseholdMemberRepository.class);
            MemberDietAssignmentRepository assignRepo = mock(MemberDietAssignmentRepository.class);
            DietRuleRepository dietRuleRepo = mock(DietRuleRepository.class);
            MemberExclusionRepository exclRepo = mock(MemberExclusionRepository.class);
            MemberAllergenTagRepository tagRepo = mock(MemberAllergenTagRepository.class);
            HouseholdPreferencesRepository prefsRepo = mock(HouseholdPreferencesRepository.class);
            RecipeRepository recipeRepo = mock(RecipeRepository.class);
            RecipeIngredientRepository riRepo = mock(RecipeIngredientRepository.class);
            IngredientAliasRepository aliasRepo = mock(IngredientAliasRepository.class);
            MealTemplateRepository templateRepo = mock(MealTemplateRepository.class);
            IngredientQueryService ingQueryService = mock(IngredientQueryService.class);
            LocationRepository locRepo = mock(LocationRepository.class);
            PriceObservationRepository obsRepo = mock(PriceObservationRepository.class);
            PriceMarkupConfigRepository markupRepo = mock(PriceMarkupConfigRepository.class);
            IngredientNutritionRepository nutritionRepo = mock(IngredientNutritionRepository.class);

            lenient().when(memberRepo.findAllByHouseholdIdOrderByIdAsc(anyLong()))
                    .thenAnswer(inv -> membersByHh.getOrDefault(inv.getArgument(0), List.of()));
            lenient().when(prefsRepo.findById(anyLong()))
                    .thenAnswer(inv -> Optional.ofNullable(prefsByHh.get(inv.getArgument(0))));
            lenient().when(assignRepo.findAllByMemberIdInWithProfile(anyCollection()))
                    .thenAnswer(inv -> {
                        Collection<Long> ids = inv.getArgument(0);
                        return ids.stream()
                                .flatMap(id -> assignmentsByMember.getOrDefault(id, List.of()).stream())
                                .toList();
                    });
            lenient().when(dietRuleRepo.findAllByDietProfileIdInWithProfile(anyCollection()))
                    .thenAnswer(inv -> {
                        Collection<Long> ids = inv.getArgument(0);
                        return ids.stream()
                                .flatMap(id -> rulesByProfileId.getOrDefault(id, List.of()).stream())
                                .toList();
                    });
            lenient().when(exclRepo.findAllByMemberIdInWithIngredient(anyCollection()))
                    .thenAnswer(inv -> {
                        Collection<Long> ids = inv.getArgument(0);
                        return ids.stream()
                                .flatMap(id -> exclusionsByMember.getOrDefault(id, List.of()).stream())
                                .toList();
                    });
            lenient().when(tagRepo.findAllByMemberIdInOrderByIdAsc(anyCollection()))
                    .thenAnswer(inv -> {
                        Collection<Long> ids = inv.getArgument(0);
                        return ids.stream()
                                .flatMap(id -> tagsByMember.getOrDefault(id, List.of()).stream())
                                .toList();
                    });
            lenient().when(recipeRepo.findAllByPublishedTrueOrderByIdAsc())
                    .thenReturn(recipes.stream().filter(Recipe::isPublished).toList());
            lenient().when(riRepo.findAllByRecipeIdInWithIngredient(anyCollection()))
                    .thenAnswer(inv -> {
                        Collection<Long> ids = inv.getArgument(0);
                        return ids.stream()
                                .flatMap(id -> recipeLinesByRecipeId.getOrDefault(id, List.of()).stream())
                                .toList();
                    });
            lenient().when(riRepo.findAllByRecipeIdWithIngredient(anyLong()))
                    .thenAnswer(inv -> recipeLinesByRecipeId.getOrDefault(inv.getArgument(0), List.of()));
            lenient().when(aliasRepo.findAllByIngredientIdInOrderByLanguageAscAliasAsc(anyCollection()))
                    .thenAnswer(inv -> {
                        Collection<Long> ids = inv.getArgument(0);
                        return ids.stream()
                                .flatMap(id -> aliasesByIngId.getOrDefault(id, List.of()).stream())
                                .toList();
                    });
            lenient().when(templateRepo.findAllBySlotOrderByPositionAsc(any(MealType.class)))
                    .thenAnswer(inv -> templatesBySlot.getOrDefault(inv.getArgument(0), List.of()));
            lenient().when(ingQueryService.getRequiredIngredient(anyLong()))
                    .thenAnswer(inv -> ingredientById.get(inv.getArgument(0)));
            lenient().when(obsRepo.findAllForIngredientUpTo(anyLong(), any()))
                    .thenAnswer(inv -> obsByIngId.getOrDefault(inv.getArgument(0), List.of()));
            lenient().when(obsRepo.findAllByCategoryUpTo(any(), any())).thenReturn(List.of());
            lenient().when(markupRepo.findAll()).thenReturn(List.of());
            lenient().when(nutritionRepo.findAllByIngredientIdInAndBasisWithNutrient(anyCollection(), any()))
                    .thenReturn(List.of());

            PlanningProperties planningProps = new PlanningProperties(
                    "greedy-v1", 0.70, 35, 250, 500, 250, 15, 3,
                    Map.of(
                            MemberAgeGroup.CHILD, new BigDecimal("0.60"),
                            MemberAgeGroup.TEEN, new BigDecimal("0.90"),
                            MemberAgeGroup.ADULT, new BigDecimal("1.00"),
                            MemberAgeGroup.SENIOR, new BigDecimal("0.85")),
                    new PlanningProperties.ScoringWeights(30, 20, 20, 15, 15, 8));
            OptimizationProperties optProps = new OptimizationProperties(
                    "cpsat-v1", 30, 5.0, 4, 42, 2, 2, 0,
                    new OptimizationProperties.NutritionBounds(false, 1200, 3200, 35),
                    new OptimizationProperties.ObjectiveWeights(1, 5_000, 2_000, 1));

            RecipeNutritionService nutritionService = new RecipeNutritionService(nutritionRepo);
            RuleEngine ruleEngine = new RuleEngine(
                    hhService, memberRepo, assignRepo, dietRuleRepo, exclRepo, tagRepo,
                    prefsRepo, recipeRepo, riRepo, aliasRepo, planningProps);
            this.planVerifier = new PlanVerifier(
                    memberRepo, assignRepo, dietRuleRepo, exclRepo, tagRepo, prefsRepo, riRepo, aliasRepo);
            PriceService priceService = new PriceService(ingQueryService, locRepo, obsRepo, markupRepo);
            GroceryEngine groceryEngine = new GroceryEngine(priceService, obsRepo, planningProps);
            RecipeScorer recipeScorer = new RecipeScorer(planningProps, nutritionRepo);
            ServingsCalculator servingsCalculator = new ServingsCalculator(planningProps);

            GreedyPlanner greedyPlanner = new GreedyPlanner(
                    ruleEngine, recipeScorer, servingsCalculator, templateRepo,
                    memberRepo, groceryEngine, priceService, planVerifier, planningProps);
            PlanModelBuilder modelBuilder = new PlanModelBuilder();
            InfeasibilityDiagnoser diagnoser = new InfeasibilityDiagnoser(modelBuilder);
            this.planSolver = new PlanSolver(
                    ruleEngine, recipeScorer, servingsCalculator, templateRepo, memberRepo,
                    groceryEngine, priceService, planVerifier, nutritionService,
                    greedyPlanner, modelBuilder, diagnoser, planningProps, optProps);
        }

        static FixtureWorld load(Path dataDir, Path fixturesDir) throws Exception {
            return new FixtureWorld(dataDir, fixturesDir);
        }

        Household registerHousehold(
                String name,
                List<MemberAgeGroup> extraMembers,
                List<MemberProfileSpec> memberConfigs,
                List<String> likedCuisines,
                short maxSpice,
                int maxCookMin,
                List<String> equipment,
                List<MealType> slots,
                short maxRepeats) throws Exception {
            long hhId = idSeq.incrementAndGet();
            Household hh = new Household(name, owner, "Bengaluru");
            setField(hh, "id", hhId);

            List<HouseholdMember> members = new ArrayList<>();
            HouseholdMember primary = new HouseholdMember(hh, owner, "Owner", MemberAgeGroup.ADULT, true);
            setField(primary, "id", idSeq.incrementAndGet());
            members.add(primary);
            for (int i = 0; i < extraMembers.size(); i++) {
                HouseholdMember extra = new HouseholdMember(hh, null, "Member-" + i, extraMembers.get(i), false);
                setField(extra, "id", idSeq.incrementAndGet());
                members.add(extra);
            }
            membersByHh.put(hhId, members);

            for (int i = 0; i < members.size(); i++) {
                HouseholdMember m = members.get(i);
                MemberProfileSpec spec = i < memberConfigs.size() ? memberConfigs.get(i) : memberConfigs.get(0);
                List<MemberDietAssignment> assigns = new ArrayList<>();
                for (String code : spec.profiles()) {
                    assigns.add(new MemberDietAssignment(m, profileByCode.get(code)));
                }
                assignmentsByMember.put(m.getId(), assigns);

                List<MemberExclusion> excls = new ArrayList<>();
                for (ExclSpec ex : spec.exclusions()) {
                    excls.add(new MemberExclusion(m, ingredientById.get(ex.ingredientId()), ex.kind(), false));
                }
                exclusionsByMember.put(m.getId(), excls);

                List<MemberAllergenTag> tags = new ArrayList<>();
                for (String tag : spec.allergenTags()) {
                    tags.add(new MemberAllergenTag(m, tag));
                }
                tagsByMember.put(m.getId(), tags);
            }

            prefsByHh.put(hhId, new HouseholdPreferences(
                    hh, likedCuisines, maxSpice, maxCookMin, equipment, slots, maxRepeats));
            return hh;
        }

        private void loadIngredients(Path csv) throws Exception {
            try (Reader r = Files.newBufferedReader(csv, StandardCharsets.UTF_8);
                 CSVParser p = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build().parse(r)) {
                for (CSVRecord rec : p) {
                    String name = rec.get("name").trim();
                    IngredientCategory cat = IngredientCategory.valueOf(rec.get("category").trim());
                    BaseUnit unit = BaseUnit.valueOf(rec.get("base_unit").trim());
                    String densRaw = rec.get("density_g_per_ml").trim();
                    BigDecimal dens = densRaw.isEmpty() ? null : new BigDecimal(densRaw);
                    short yield = Short.parseShort(rec.get("edible_yield_pct").trim());
                    boolean staple = Boolean.parseBoolean(rec.get("is_staple").trim());
                    boolean perishable = Boolean.parseBoolean(rec.get("is_perishable").trim());
                    String shelfRaw = rec.get("shelf_life_days").trim();
                    Integer shelf = shelfRaw.isEmpty() ? null : Integer.parseInt(shelfRaw);
                    String tagsRaw = rec.get("allergen_tags").trim();
                    List<String> tags = tagsRaw.isEmpty() ? List.of()
                            : List.of(tagsRaw.split("\\s*\\|\\s*"));
                    boolean complete = Boolean.parseBoolean(rec.get("allergen_data_complete").trim());

                    Ingredient ing = new Ingredient(name, cat, unit, dens, yield, staple, perishable, shelf, tags, complete);
                    long id = idSeq.incrementAndGet();
                    setField(ing, "id", id);
                    ingredientByName.put(name.toLowerCase(Locale.ROOT), ing);
                    ingredientById.put(id, ing);
                }
            }
        }

        private void loadAliases(Path csv) throws Exception {
            try (Reader r = Files.newBufferedReader(csv, StandardCharsets.UTF_8);
                 CSVParser p = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build().parse(r)) {
                for (CSVRecord rec : p) {
                    Ingredient ing = ingredientByName.get(rec.get("ingredient_name").trim().toLowerCase(Locale.ROOT));
                    if (ing != null) {
                        aliasesByIngId.computeIfAbsent(ing.getId(), k -> new ArrayList<>())
                                .add(new IngredientAlias(ing, rec.get("alias").trim(), rec.get("language").trim()));
                    }
                }
            }
        }

        private void loadManualPrices(Path csv) throws Exception {
            ImportRun run = new ImportRun("manual", "csv", Instant.now());
            try (Reader r = Files.newBufferedReader(csv, StandardCharsets.UTF_8);
                 CSVParser p = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build().parse(r)) {
                for (CSVRecord rec : p) {
                    Ingredient ing = ingredientByName.get(rec.get("ingredient_name").trim().toLowerCase(Locale.ROOT));
                    double qty = Double.parseDouble(rec.get("package_qty").trim());
                    String unit = rec.get("package_unit").trim().toLowerCase(Locale.ROOT);
                    int qtyG = switch (unit) {
                        case "kg" -> (int) Math.round(qty * 1000.0);
                        case "ltr", "ml" -> (int) Math.round((unit.equals("ltr") ? qty * 1000.0 : qty)
                                * (ing.getDensityGPerMl() != null ? ing.getDensityGPerMl().doubleValue() : 1.0));
                        default -> (int) Math.round(qty);
                    };
                    int pricePaise = (int) Math.round(Double.parseDouble(rec.get("price_rs").trim()) * 100.0);
                    int perKg = (int) Math.round(pricePaise * 1000.0 / Math.max(1, qtyG));
                    LocalDate obsDate = LocalDate.parse(rec.get("observed_at").trim());
                    PriceObservation po = new PriceObservation(
                            ing, null, qtyG, pricePaise, perKg, PriceSourceType.MANUAL, obsDate,
                            "fixture-manual", rec.get("store_name").trim(), true, run);
                    setField(po, "id", idSeq.incrementAndGet());
                    obsByIngId.computeIfAbsent(ing.getId(), k -> new ArrayList<>()).add(po);
                }
            }
        }

        private void loadDiet(Path profilesCsv, Path rulesCsv) throws Exception {
            try (Reader r = Files.newBufferedReader(profilesCsv, StandardCharsets.UTF_8);
                 CSVParser p = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build().parse(r)) {
                for (CSVRecord rec : p) {
                    DietProfile dp = new DietProfile(
                            rec.get("code").trim(), rec.get("name").trim(), rec.get("description").trim(), true);
                    setField(dp, "id", idSeq.incrementAndGet());
                    profileByCode.put(dp.getCode(), dp);
                }
            }
            try (Reader r = Files.newBufferedReader(rulesCsv, StandardCharsets.UTF_8);
                 CSVParser p = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build().parse(r)) {
                for (CSVRecord rec : p) {
                    DietProfile dp = profileByCode.get(rec.get("profile_code").trim());
                    DietRule rule = new DietRule(
                            dp,
                            DietRuleType.valueOf(rec.get("rule_type").trim()),
                            rec.get("target_value").trim(),
                            rec.get("note").trim());
                    setField(rule, "id", idSeq.incrementAndGet());
                    rulesByProfileId.computeIfAbsent(dp.getId(), k -> new ArrayList<>()).add(rule);
                }
            }
        }

        private void loadTemplates(Path csv) throws Exception {
            try (Reader r = Files.newBufferedReader(csv, StandardCharsets.UTF_8);
                 CSVParser p = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build().parse(r)) {
                for (CSVRecord rec : p) {
                    MealTemplate mt = new MealTemplate(
                            MealType.valueOf(rec.get("slot").trim()),
                            RecipeRole.valueOf(rec.get("role").trim()),
                            Short.parseShort(rec.get("position").trim()),
                            Boolean.parseBoolean(rec.get("is_required").trim()));
                    templatesBySlot.computeIfAbsent(mt.getSlot(), k -> new ArrayList<>()).add(mt);
                }
            }
            templatesBySlot.values().forEach(l -> l.sort(Comparator.comparingInt(MealTemplate::getPosition)));
        }

        private void loadRecipes(Path recipesDir) throws Exception {
            ObjectMapper mapper = new ObjectMapper();
            RecipeValidationService validator = new RecipeValidationService();
            try (Stream<Path> files = Files.list(recipesDir)) {
                List<Path> sorted = files.filter(f -> f.toString().endsWith(".json")).sorted().toList();
                for (Path file : sorted) {
                    RecipeJsonInput input = mapper.readValue(file.toFile(), RecipeJsonInput.class);
                    RecipeRole role = RecipeRole.valueOf(input.role().trim().toUpperCase(Locale.ROOT));
                    List<MealType> mts = input.mealTypes().stream()
                            .map(m -> MealType.valueOf(m.trim().toUpperCase(Locale.ROOT))).toList();
                    boolean allComplete = true;
                    BigDecimal totalReq = BigDecimal.ZERO;
                    for (RecipeJsonInput.IngredientLineInput li : input.ingredients()) {
                        Ingredient ing = ingredientByName.get(li.ingredient().trim().toLowerCase(Locale.ROOT));
                        if (!ing.isAllergenDataComplete()) {
                            allComplete = false;
                        }
                        if (!Boolean.TRUE.equals(li.optional())) {
                            totalReq = totalReq.add(li.quantity());
                        }
                    }
                    BigDecimal perServ = totalReq.divide(input.baseServings(), 2, RoundingMode.HALF_UP);
                    boolean published = validator.evaluatePublishability(role, perServ, allComplete).published();

                    Recipe r = new Recipe(
                            input.slug(), input.name(), input.description(), role, mts, input.cuisine(),
                            input.region(), input.prepMin(), input.cookMin(), input.baseServings(),
                            input.spiceLevel(), input.methods() != null ? input.methods() : List.of(),
                            input.equipment() != null ? input.equipment() : List.of(),
                            Boolean.TRUE.equals(input.isBatchFriendly()),
                            Boolean.TRUE.equals(input.leftoverOk()),
                            true, published, allComplete, null, "fixture");
                    long id = idSeq.incrementAndGet();
                    setField(r, "id", id);
                    recipes.add(r);

                    List<RecipeIngredient> lines = new ArrayList<>();
                    for (RecipeJsonInput.IngredientLineInput li : input.ingredients()) {
                        Ingredient ing = ingredientByName.get(li.ingredient().trim().toLowerCase(Locale.ROOT));
                        ScalingType st = validator.resolveScalingType(ing, li.scalingType());
                        lines.add(new RecipeIngredient(
                                r, ing, li.quantity(), li.quantity(), li.unit(), st,
                                Boolean.TRUE.equals(li.optional()), li.prepNote() != null ? li.prepNote() : ""));
                    }
                    recipeLinesByRecipeId.put(id, lines);
                }
            }
        }

        private static void setField(Object target, String name, Object val) throws Exception {
            Field f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            f.set(target, val);
        }
    }
}
