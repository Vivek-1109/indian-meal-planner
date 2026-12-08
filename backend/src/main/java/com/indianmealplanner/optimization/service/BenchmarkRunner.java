package com.indianmealplanner.optimization.service;

import com.indianmealplanner.budget.dto.UpsertMonthlyBudgetRequest;
import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.dietary.dto.UpdateHouseholdDietRequest;
import com.indianmealplanner.dietary.model.ExclusionKind;
import com.indianmealplanner.dietary.service.HouseholdDietService;
import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.grocery.service.GroceryEngine;
import com.indianmealplanner.household.dto.AddHouseholdMemberRequest;
import com.indianmealplanner.household.dto.CreateHouseholdRequest;
import com.indianmealplanner.household.dto.HouseholdResponse;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.household.repository.HouseholdRepository;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import com.indianmealplanner.mealplan.service.GreedyPlanner;
import com.indianmealplanner.optimization.model.PlanningAlgorithm;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.user.model.User;
import com.indianmealplanner.user.repository.UserRepository;
import com.indianmealplanner.user.service.UserService;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Benchmarks {@link GreedyPlanner} against OR-Tools CP-SAT {@link PlanSolver} across the 20 household scenarios
 * plus 7-day, 14-day, and 31-day planning windows, writing transparent measurements to {@code docs/optimizer-comparison.md}.
 */
@Component
public class BenchmarkRunner {

    private static final List<String> ALL_EQUIPMENT = List.of(
            "pan", "tawa", "pressure_cooker", "bowl", "mixer", "steamer");

    private final UserService userService;
    private final UserRepository userRepository;
    private final HouseholdServiceBridge householdBridge;
    private final IngredientRepository ingredientRepository;
    private final PlanSolver planSolver;
    private final BudgetLedgerService budgetLedgerService;

    public BenchmarkRunner(
            UserService userService,
            UserRepository userRepository,
            com.indianmealplanner.household.service.HouseholdService householdService,
            HouseholdRepository householdRepository,
            HouseholdDietService dietService,
            IngredientRepository ingredientRepository,
            PlanSolver planSolver,
            BudgetLedgerService budgetLedgerService) {
        this.userService = userService;
        this.userRepository = userRepository;
        this.householdBridge = new HouseholdServiceBridge(householdService, householdRepository, dietService);
        this.ingredientRepository = ingredientRepository;
        this.planSolver = planSolver;
        this.budgetLedgerService = budgetLedgerService;
    }

    @Transactional
    public List<ComparisonRow> runFullSuiteAndWriteReport(Path outputFile, String catalogLabel) throws IOException {
        User benchmarkUser = userRepository.findByEmail("benchmark-suite@indianmealplanner.local")
                .orElseGet(() -> userService.createUser(
                        "benchmark-suite@indianmealplanner.local", "benchmark-hash", "Benchmark Runner"));
        Long ownerId = benchmarkUser.getId();

        Long peanutId = optionalIngredientId("peanut");
        Long paneerId = optionalIngredientId("paneer");
        Long tomatoId = optionalIngredientId("tomato");
        Long onionId = optionalIngredientId("onion");

        List<ScenarioSpec> specs = buildBenchmarkScenarios(peanutId, paneerId, tomatoId, onionId);
        List<ComparisonRow> rows = new ArrayList<>(specs.size());

        for (ScenarioSpec spec : specs) {
            ComparisonRow row = executeScenario(ownerId, spec);
            rows.add(row);
        }

        writeMarkdownReport(outputFile, catalogLabel, rows);
        return rows;
    }

    public ComparisonRow executeComparison(
            Household household,
            String scenarioName,
            LocalDate startDate,
            LocalDate endDate,
            List<MealType> slots,
            RuleEngine.PlanningConstraints overrides,
            Map<Long, BigDecimal> alreadyHave,
            Long locationId,
            LocalDate asOfDate,
            BudgetLedgerService.WindowBudgetAllowance allowance,
            Long seed) {
        OptimizationResult greedy = planSolver.solve(
                household, startDate, endDate, slots, overrides, alreadyHave,
                locationId, asOfDate, allowance, seed, PlanningAlgorithm.GREEDY);
        OptimizationResult opt = planSolver.solve(
                household, startDate, endDate, slots, overrides, alreadyHave,
                locationId, asOfDate, allowance, seed, PlanningAlgorithm.OPTIMIZED);

        return ComparisonRow.fromResults(scenarioName, (int) (java.time.temporal.ChronoUnit.DAYS.between(
                startDate, endDate) + 1L), greedy, opt);
    }

    private ComparisonRow executeScenario(Long ownerId, ScenarioSpec spec) {
        String hhName = "Bench-" + spec.name();
        HouseholdResponse hhResp = householdBridge.createOrResetHousehold(
                ownerId, hhName, "Bengaluru", spec.extraMembers(), spec.memberConfigs(),
                spec.likedCuisines(), spec.maxSpice(), spec.maxCookMin(), spec.equipment(),
                spec.slots(), spec.maxRepeats());

        YearMonth startMonth = YearMonth.from(spec.startDate());
        YearMonth endMonth = YearMonth.from(spec.endDate());
        budgetLedgerService.upsertBudget(ownerId, hhResp.id(), startMonth,
                new UpsertMonthlyBudgetRequest(spec.monthlyBudgetPaise(), (short) 35));
        if (!endMonth.equals(startMonth)) {
            budgetLedgerService.upsertBudget(ownerId, hhResp.id(), endMonth,
                    new UpsertMonthlyBudgetRequest(spec.monthlyBudgetPaise(), (short) 35));
        }

        BudgetLedgerService.WindowBudgetAllowance allowance = budgetLedgerService.computeWindowBudget(
                hhResp.id(), spec.startDate(), spec.endDate());
        Household household = householdBridge.getEntity(hhResp.id());

        return executeComparison(
                household,
                spec.name(),
                spec.startDate(),
                spec.endDate(),
                spec.slots(),
                null,
                spec.alreadyHave(),
                null,
                LocalDate.of(2026, 12, 7),
                allowance,
                42L);
    }

    public static void writeMarkdownReport(Path outputFile, String catalogLabel, List<ComparisonRow> rows)
            throws IOException {
        if (outputFile.getParent() != null) {
            Files.createDirectories(outputFile.getParent());
        }
        StringBuilder md = new StringBuilder();
        md.append("# CP-SAT Optimizer vs Greedy Planner Benchmark\n\n");
        md.append("- **Catalog / Data Basis**: ").append(catalogLabel).append("\n");
        md.append("- **Scenarios Evaluated**: ").append(rows.size())
                .append(" (20 household/dietary scenarios + 7d/14d/31d window stress runs)\n\n");

        long bothFeasibleCount = rows.stream().filter(ComparisonRow::bothFeasible).count();
        long optOnlyFeasible = rows.stream().filter(r -> !r.greedyFeasible() && r.optFeasible()).count();
        long bothInfeasible = rows.stream().filter(r -> !r.greedyFeasible() && !r.optFeasible()).count();

        long optConsWins = rows.stream().filter(r -> r.bothFeasible() && r.optCostPaise() < r.greedyCostPaise()).count();
        long consTies = rows.stream().filter(r -> r.bothFeasible() && r.optCostPaise().equals(r.greedyCostPaise())).count();
        long greedyConsWins = rows.stream().filter(r -> r.bothFeasible() && r.greedyCostPaise() < r.optCostPaise()).count();

        long optPurchWins = rows.stream()
                .filter(r -> r.bothFeasible() && r.optPurchasePaise() < r.greedyPurchasePaise()).count();
        long purchTies = rows.stream()
                .filter(r -> r.bothFeasible() && r.optPurchasePaise().equals(r.greedyPurchasePaise())).count();
        long greedyPurchWins = rows.stream()
                .filter(r -> r.bothFeasible() && r.greedyPurchasePaise() < r.optPurchasePaise()).count();

        md.append("## Summary\n\n");
        md.append("- Both feasible cases: ").append(bothFeasibleCount).append("\n");
        md.append("- Cases where ONLY CP-SAT found a feasible plan (Greedy infeasible): ").append(optOnlyFeasible).append("\n");
        md.append("- True infeasible cases under both planners: ").append(bothInfeasible).append("\n");
        md.append("- Consumption cost (both feasible): CP-SAT strictly lower = ").append(optConsWins)
                .append(", ties = ").append(consTies)
                .append(", Greedy strictly lower = ").append(greedyConsWins).append("\n");
        md.append("- Shopping purchase cost (both feasible): CP-SAT strictly lower = ").append(optPurchWins)
                .append(", ties = ").append(purchTies)
                .append(", Greedy strictly lower = ").append(greedyPurchWins).append("\n\n");

        md.append("## Scenario Measurements\n\n");
        md.append("| Scenario | Days | Greedy / Opt | Cons Cost Rs (G/O) | Purchase Cost Rs (G/O) | ")
                .append("Pref (G/O) | Distinct Recipes (G/O) | Fresh Items (G/O) | ")
                .append("Fresh Waste g (G/O) | Runtime ms (G/O) | Solver Status |\n");
        md.append("|---|---:|---|---|---|---|---|---|---|---|---|\n");

        for (ComparisonRow r : rows) {
            md.append("| ").append(r.scenario())
                    .append(" | ").append(r.days())
                    .append(" | ").append(r.greedyFeasible() ? "FEASIBLE" : "INFEASIBLE")
                    .append(" / ").append(r.optFeasible() ? "FEASIBLE" : "INFEASIBLE")
                    .append(" | ").append(formatPaise(r.greedyCostPaise())).append(" / ").append(formatPaise(r.optCostPaise()))
                    .append(" | ").append(formatPaise(r.greedyPurchasePaise())).append(" / ").append(formatPaise(r.optPurchasePaise()))
                    .append(" | ").append(r.greedyPrefScore()).append(" / ").append(r.optPrefScore())
                    .append(" | ").append(r.greedyDistinctRecipes()).append(" / ").append(r.optDistinctRecipes())
                    .append(" | ").append(r.greedyFreshIngredients()).append(" / ").append(r.optFreshIngredients())
                    .append(" | ").append(r.greedyWasteGrams()).append(" / ").append(r.optWasteGrams())
                    .append(" | ").append(r.greedyRuntimeMs()).append(" / ").append(r.optRuntimeMs())
                    .append(" | ").append(r.solverStatus())
                    .append(" |\n");
        }

        Files.writeString(outputFile, md.toString(), StandardCharsets.UTF_8);
    }

    private static String formatPaise(Long paise) {
        if (paise == null) {
            return "-";
        }
        return BigDecimal.valueOf(paise).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP).toString();
    }

    private Long optionalIngredientId(String name) {
        return ingredientRepository.findByName(name).map(Ingredient::getId).orElse(null);
    }

    private List<ScenarioSpec> buildBenchmarkScenarios(
            Long peanutId, Long paneerId, Long tomatoId, Long onionId) {
        List<MealType> stdSlots = List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER);
        LocalDate wStart = LocalDate.of(2026, 12, 1);
        LocalDate wEnd7 = LocalDate.of(2026, 12, 7);

        List<ScenarioSpec> specs = new ArrayList<>();
        specs.add(simple("01-single-student", List.of(), List.of("VEGETARIAN"), (short) 3, 30, (short) 6,
                700_000L, wStart, wEnd7, stdSlots));
        specs.add(simple("02-couple", List.of(MemberAgeGroup.ADULT), List.of("VEGETARIAN"), (short) 3, 30, (short) 6,
                1_400_000L, wStart, wEnd7, stdSlots));
        specs.add(simple("03-family-4", List.of(MemberAgeGroup.ADULT, MemberAgeGroup.TEEN, MemberAgeGroup.CHILD),
                List.of("VEGETARIAN"), (short) 3, 35, (short) 6, 2_500_000L, wStart, wEnd7, stdSlots));
        specs.add(simple("04-senior-mild", List.of(MemberAgeGroup.SENIOR), List.of("VEGETARIAN"),
                (short) 2, 30, (short) 6, 1_400_000L, wStart, wEnd7, stdSlots));
        specs.add(simple("05-vegan", List.of(), List.of("VEGAN"), (short) 3, 30, (short) 6,
                800_000L, wStart, wEnd7, stdSlots));
        specs.add(simple("06-eggetarian", List.of(), List.of("EGGETARIAN"), (short) 3, 30, (short) 6,
                900_000L, wStart, wEnd7, stdSlots));
        specs.add(simple("07-jain-strict", List.of(), List.of("JAIN_STRICT"), (short) 2, 30, (short) 6,
                900_000L, wStart, wEnd7, stdSlots));
        specs.add(simple("08-jain-no-root", List.of(), List.of("JAIN_NO_ROOT_VEG"), (short) 2, 30, (short) 6,
                900_000L, wStart, wEnd7, stdSlots));
        specs.add(simple("09-jain-no-onion-garlic", List.of(), List.of("JAIN_NO_ONION_GARLIC"),
                (short) 3, 30, (short) 6, 900_000L, wStart, wEnd7, stdSlots));
        specs.add(withAllergy("10-peanut-allergy", peanutId, "peanut", wStart, wEnd7, stdSlots));
        specs.add(withIntolerance("11-dairy-intolerance", paneerId, "dairy", wStart, wEnd7, stdSlots));
        specs.add(new ScenarioSpec(
                "12-mixed-jain-nonveg", List.of(MemberAgeGroup.ADULT),
                List.of(new MemberDietSpec(List.of("JAIN_STRICT"), List.of(), List.of()),
                        new MemberDietSpec(List.of("NON_VEGETARIAN"), List.of(), List.of())),
                List.of("Gujarati"), (short) 3, 30, ALL_EQUIPMENT, (short) 6, 1_400_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5), stdSlots, Map.of()));
        specs.add(simple("13-tight-budget", List.of(), List.of("VEGETARIAN"), (short) 3, 30, (short) 6,
                10_000L, wStart, wEnd7, stdSlots));
        specs.add(simple("14-tiny-pool", List.of(), List.of("VEGETARIAN"), (short) 3, 30, (short) 1,
                900_000L, wStart, wEnd7, stdSlots));
        specs.add(simple("15-1day", List.of(), List.of("VEGETARIAN"), (short) 3, 30, (short) 2,
                700_000L, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 7), stdSlots));
        specs.add(simple("16-14day", List.of(), List.of("VEGETARIAN"), (short) 3, 30, (short) 10,
                800_000L, wStart, LocalDate.of(2026, 12, 14), stdSlots));
        specs.add(simple("17-31day", List.of(), List.of("VEGETARIAN"), (short) 3, 30, (short) 35,
                1_500_000L, wStart, LocalDate.of(2026, 12, 31), stdSlots));
        specs.add(simple("18-cross-month", List.of(), List.of("VEGETARIAN"), (short) 3, 30, (short) 6,
                900_000L, LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 3), stdSlots));
        specs.add(new ScenarioSpec(
                "19-limited-equipment", List.of(),
                List.of(new MemberDietSpec(List.of("NON_VEGETARIAN"), List.of(), List.of())),
                List.of("North Indian", "Gujarati"), (short) 4, 35, List.of("pan", "bowl"), (short) 5, 900_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4),
                List.of(MealType.BREAKFAST, MealType.LUNCH), Map.of()));
        specs.add(new ScenarioSpec(
                "20-dislike-and-pantry", List.of(),
                List.of(new MemberDietSpec(List.of("VEGETARIAN"),
                        tomatoId != null ? List.of(new UpdateHouseholdDietRequest.MemberExclusionInput(
                                tomatoId, ExclusionKind.DISLIKE, false)) : List.of(),
                        List.of())),
                List.of("North Indian", "Gujarati"), (short) 3, 30, ALL_EQUIPMENT, (short) 6, 800_000L,
                wStart, wEnd7, stdSlots, onionId != null ? Map.of(onionId, new BigDecimal("500")) : Map.of()));
        return specs;
    }

    private static ScenarioSpec simple(
            String name,
            List<MemberAgeGroup> extraMembers,
            List<String> profiles,
            short maxSpice,
            int maxCookMin,
            short maxRepeats,
            long monthlyBudgetPaise,
            LocalDate startDate,
            LocalDate endDate,
            List<MealType> slots) {
        return new ScenarioSpec(
                name, extraMembers,
                List.of(new MemberDietSpec(profiles, List.of(), List.of())),
                List.of("North Indian", "Gujarati"), maxSpice, maxCookMin, ALL_EQUIPMENT,
                maxRepeats, monthlyBudgetPaise, startDate, endDate, slots, Map.of());
    }

    private static ScenarioSpec withAllergy(
            String name, Long ingredientId, String tag, LocalDate start, LocalDate end, List<MealType> slots) {
        List<UpdateHouseholdDietRequest.MemberExclusionInput> ex = ingredientId != null
                ? List.of(new UpdateHouseholdDietRequest.MemberExclusionInput(ingredientId, ExclusionKind.ALLERGY, false))
                : List.of();
        return new ScenarioSpec(
                name, List.of(), List.of(new MemberDietSpec(List.of("VEGETARIAN"), ex, List.of(tag))),
                List.of("North Indian", "Gujarati"), (short) 3, 30, ALL_EQUIPMENT,
                (short) 6, 900_000L, start, end, slots, Map.of());
    }

    private static ScenarioSpec withIntolerance(
            String name, Long ingredientId, String tag, LocalDate start, LocalDate end, List<MealType> slots) {
        List<UpdateHouseholdDietRequest.MemberExclusionInput> ex = ingredientId != null
                ? List.of(new UpdateHouseholdDietRequest.MemberExclusionInput(ingredientId, ExclusionKind.INTOLERANCE, false))
                : List.of();
        return new ScenarioSpec(
                name, List.of(), List.of(new MemberDietSpec(List.of("VEGETARIAN"), ex, List.of(tag))),
                List.of("North Indian", "Gujarati"), (short) 3, 30, ALL_EQUIPMENT,
                (short) 6, 900_000L, start, end, slots, Map.of());
    }

    private record MemberDietSpec(
            List<String> profiles,
            List<UpdateHouseholdDietRequest.MemberExclusionInput> exclusions,
            List<String> allergenTags) {
    }

    private record ScenarioSpec(
            String name,
            List<MemberAgeGroup> extraMembers,
            List<MemberDietSpec> memberConfigs,
            List<String> likedCuisines,
            short maxSpice,
            int maxCookMin,
            List<String> equipment,
            short maxRepeats,
            long monthlyBudgetPaise,
            LocalDate startDate,
            LocalDate endDate,
            List<MealType> slots,
            Map<Long, BigDecimal> alreadyHave) {
    }

    private static final class HouseholdServiceBridge {
        private final com.indianmealplanner.household.service.HouseholdService householdService;
        private final HouseholdRepository householdRepository;
        private final HouseholdDietService dietService;

        private HouseholdServiceBridge(
                com.indianmealplanner.household.service.HouseholdService householdService,
                HouseholdRepository householdRepository,
                HouseholdDietService dietService) {
            this.householdService = householdService;
            this.householdRepository = householdRepository;
            this.dietService = dietService;
        }

        private HouseholdResponse createOrResetHousehold(
                Long ownerId,
                String name,
                String city,
                List<MemberAgeGroup> extraMembers,
                List<MemberDietSpec> memberConfigs,
                List<String> likedCuisines,
                short maxSpice,
                int maxCookMin,
                List<String> equipment,
                List<MealType> slots,
                short maxRepeats) {
            householdRepository.findAllAccessibleByUserId(ownerId).stream()
                    .filter(h -> h.getName().equals(name))
                    .findFirst()
                    .ifPresent(householdRepository::delete);

            HouseholdResponse hh = householdService.createHousehold(
                    ownerId, new CreateHouseholdRequest(name, city));
            List<Long> memberIds = new ArrayList<>();
            memberIds.add(hh.members().get(0).id());
            for (int i = 0; i < extraMembers.size(); i++) {
                memberIds.add(householdService.addMember(ownerId, hh.id(),
                        new AddHouseholdMemberRequest("Member-" + i, extraMembers.get(i), false, false)).id());
            }

            List<UpdateHouseholdDietRequest.MemberDietInput> dietInputs = new ArrayList<>();
            for (int i = 0; i < memberConfigs.size() && i < memberIds.size(); i++) {
                MemberDietSpec cfg = memberConfigs.get(i);
                dietInputs.add(new UpdateHouseholdDietRequest.MemberDietInput(
                        memberIds.get(i), cfg.profiles(), cfg.exclusions(), cfg.allergenTags()));
            }
            if (dietInputs.size() < memberIds.size() && !memberConfigs.isEmpty()) {
                MemberDietSpec primary = memberConfigs.get(0);
                for (int i = dietInputs.size(); i < memberIds.size(); i++) {
                    dietInputs.add(new UpdateHouseholdDietRequest.MemberDietInput(
                            memberIds.get(i), primary.profiles(), primary.exclusions(), primary.allergenTags()));
                }
            }

            dietService.updateHouseholdDiet(ownerId, hh.id(), new UpdateHouseholdDietRequest(
                    dietInputs,
                    new UpdateHouseholdDietRequest.HouseholdPreferencesInput(
                            likedCuisines, maxSpice, maxCookMin, equipment, slots, maxRepeats)));
            return hh;
        }

        private Household getEntity(Long id) {
            return householdRepository.findById(id).orElseThrow();
        }
    }

    public record ComparisonRow(
            String scenario,
            int days,
            boolean greedyFeasible,
            boolean optFeasible,
            Long greedyCostPaise,
            Long optCostPaise,
            Long greedyPurchasePaise,
            Long optPurchasePaise,
            long greedyPrefScore,
            long optPrefScore,
            int greedyDistinctRecipes,
            int optDistinctRecipes,
            long greedyFreshIngredients,
            long optFreshIngredients,
            long greedyWasteGrams,
            long optWasteGrams,
            long greedyRuntimeMs,
            long optRuntimeMs,
            String solverStatus) {

        boolean bothFeasible() {
            return greedyFeasible && optFeasible;
        }

        static ComparisonRow fromResults(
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
                    sumPreferenceScore(greedy),
                    sumPreferenceScore(opt),
                    countDistinctRecipes(greedy),
                    countDistinctRecipes(opt),
                    countFreshIngredients(greedy),
                    countFreshIngredients(opt),
                    computeFreshWasteGrams(greedy),
                    computeFreshWasteGrams(opt),
                    greedy.runtimeMs(),
                    opt.runtimeMs(),
                    opt.solverStatus().name());
        }

        private static long sumPreferenceScore(OptimizationResult res) {
            if (!res.feasible() || res.recipeScores() == null) {
                return 0L;
            }
            return res.entries().stream()
                    .mapToLong(e -> res.recipeScores().getOrDefault(e.recipe().getId(), 0))
                    .sum();
        }

        private static int countDistinctRecipes(OptimizationResult res) {
            if (!res.feasible()) {
                return 0;
            }
            return (int) res.entries().stream().map(e -> e.recipe().getId()).distinct().count();
        }

        private static long countFreshIngredients(OptimizationResult res) {
            if (!res.feasible() || res.grocery() == null) {
                return 0L;
            }
            return res.grocery().lines().stream()
                    .filter(l -> !l.staple() && l.qtyToBuyG() > 0)
                    .count();
        }

        private static long computeFreshWasteGrams(OptimizationResult res) {
            if (!res.feasible() || res.grocery() == null) {
                return 0L;
            }
            return res.grocery().lines().stream()
                    .filter(l -> !l.staple() && l.qtyToBuyG() > 0)
                    .mapToLong(l -> {
                        long netNeeded = l.qtyNeededG().subtract(l.alreadyHaveG())
                                .max(BigDecimal.ZERO)
                                .setScale(0, RoundingMode.CEILING)
                                .longValue();
                        return Math.max(0L, l.qtyToBuyG() - netNeeded);
                    })
                    .sum();
        }
    }
}
