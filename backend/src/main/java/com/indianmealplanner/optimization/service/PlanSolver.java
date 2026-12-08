package com.indianmealplanner.optimization.service;

import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.common.error.PlanVerificationException;
import com.indianmealplanner.dietary.model.MealTemplate;
import com.indianmealplanner.dietary.repository.MealTemplateRepository;
import com.indianmealplanner.dietary.service.PlanVerifier;
import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.grocery.service.GroceryEngine;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.mealplan.model.MealPlanItem;
import com.indianmealplanner.mealplan.service.GreedyPlanner;
import com.indianmealplanner.mealplan.service.RecipeScorer;
import com.indianmealplanner.mealplan.service.ServingsCalculator;
import com.indianmealplanner.optimization.config.OptimizationProperties;
import com.indianmealplanner.optimization.model.PlanningAlgorithm;
import com.indianmealplanner.optimization.model.SolverStatus;
import com.indianmealplanner.optimization.service.OptimizationInput.CandidateRecipe;
import com.indianmealplanner.optimization.service.OptimizationInput.DayRoleKey;
import com.indianmealplanner.optimization.service.OptimizationInput.IngredientSpec;
import com.indianmealplanner.optimization.service.OptimizationInput.PackageOption;
import com.indianmealplanner.optimization.service.OptimizationInput.SlotDayRole;
import com.indianmealplanner.optimization.service.OptimizationInput.SlotKey;
import com.indianmealplanner.optimization.service.OptimizationResult.InfeasibilityDiagnosis;
import com.indianmealplanner.optimization.service.PlanModelBuilder.BuiltModel;
import com.indianmealplanner.optimization.service.PlanModelBuilder.ModelBuildOptions;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.service.PriceService;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.service.RecipeNutritionService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates OR-Tools CP-SAT meal plan optimization over {@link RuleEngine}-approved candidates,
 * validates every produced plan via {@link PlanVerifier}, and invokes {@link InfeasibilityDiagnoser} on failure.
 */
@Service
@Transactional(readOnly = true)
public class PlanSolver {

    private static final Logger log = LoggerFactory.getLogger(PlanSolver.class);

    private final RuleEngine ruleEngine;
    private final RecipeScorer recipeScorer;
    private final ServingsCalculator servingsCalculator;
    private final MealTemplateRepository templateRepository;
    private final HouseholdMemberRepository memberRepository;
    private final GroceryEngine groceryEngine;
    private final PriceService priceService;
    private final PlanVerifier planVerifier;
    private final RecipeNutritionService nutritionService;
    private final GreedyPlanner greedyPlanner;
    private final PlanModelBuilder modelBuilder;
    private final InfeasibilityDiagnoser infeasibilityDiagnoser;
    private final PlanningProperties planningProperties;
    private final OptimizationProperties optimizationProperties;

    public PlanSolver(
            RuleEngine ruleEngine,
            RecipeScorer recipeScorer,
            ServingsCalculator servingsCalculator,
            MealTemplateRepository templateRepository,
            HouseholdMemberRepository memberRepository,
            GroceryEngine groceryEngine,
            PriceService priceService,
            PlanVerifier planVerifier,
            RecipeNutritionService nutritionService,
            GreedyPlanner greedyPlanner,
            PlanModelBuilder modelBuilder,
            InfeasibilityDiagnoser infeasibilityDiagnoser,
            PlanningProperties planningProperties,
            OptimizationProperties optimizationProperties) {
        this.ruleEngine = ruleEngine;
        this.recipeScorer = recipeScorer;
        this.servingsCalculator = servingsCalculator;
        this.templateRepository = templateRepository;
        this.memberRepository = memberRepository;
        this.groceryEngine = groceryEngine;
        this.priceService = priceService;
        this.planVerifier = planVerifier;
        this.nutritionService = nutritionService;
        this.greedyPlanner = greedyPlanner;
        this.modelBuilder = modelBuilder;
        this.infeasibilityDiagnoser = infeasibilityDiagnoser;
        this.planningProperties = planningProperties;
        this.optimizationProperties = optimizationProperties;
    }

    public OptimizationResult solve(
            Household household,
            LocalDate startDate,
            LocalDate endDate,
            List<MealType> requestedSlots,
            RuleEngine.PlanningConstraints overrides,
            Map<Long, BigDecimal> alreadyHaveGrams,
            Long locationId,
            LocalDate asOfDate,
            BudgetLedgerService.WindowBudgetAllowance budgetAllowance,
            Long seed,
            PlanningAlgorithm requestedAlgorithm) {
        PlanningAlgorithm algorithm = requestedAlgorithm != null ? requestedAlgorithm : PlanningAlgorithm.AUTO;
        long startNanos = System.nanoTime();

        GreedyPlanner.GreedyPlanResult greedyResult = greedyPlanner.generate(
                household,
                startDate,
                endDate,
                requestedSlots,
                overrides,
                alreadyHaveGrams,
                locationId,
                asOfDate,
                budgetAllowance,
                seed);

        Long greedyCostPaise = greedyResult.feasible() && greedyResult.grocery() != null
                ? greedyResult.grocery().totalConsumptionCostPaise()
                : null;

        OptimizationInput input = buildOptimizationInput(
                household,
                startDate,
                endDate,
                requestedSlots,
                alreadyHaveGrams,
                locationId,
                asOfDate,
                budgetAllowance,
                greedyResult);

        String inputHash = computeInputHash(input, seed, optimizationProperties);

        if (algorithm == PlanningAlgorithm.GREEDY) {
            long runtimeMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (!greedyResult.feasible()) {
                return infeasibleFromGreedy(greedyResult, PlanningAlgorithm.GREEDY, SolverStatus.GREEDY_ONLY,
                        planningProperties.algorithmVersion(), runtimeMs, input, inputHash, seed);
            }
            double greedyObj = modelBuilder.computeSelectionObjective(
                    input, greedyResult.entries(), optimizationProperties);
            return new OptimizationResult(
                    true,
                    PlanningAlgorithm.GREEDY,
                    SolverStatus.GREEDY_ONLY,
                    planningProperties.algorithmVersion(),
                    greedyObj,
                    greedyObj,
                    0.0,
                    runtimeMs,
                    input.candidates().size(),
                    0,
                    inputHash,
                    greedyCostPaise,
                    greedyResult.entries(),
                    greedyResult.grocery(),
                    null,
                    greedyResult.filterResult(),
                    greedyResult.recipeScores(),
                    greedyResult.priceSnapshot(),
                    greedyResult.householdServings(),
                    seed);
        }

        // Handle empty slot pools / templates before CP-SAT solve
        BuiltModel built = modelBuilder.buildModel(input, optimizationProperties, ModelBuildOptions.strict());
        if (built.hasUnfillableSlots()) {
            long runtimeMs = (System.nanoTime() - startNanos) / 1_000_000L;
            InfeasibilityDiagnosis diagnosis = infeasibilityDiagnoser.diagnose(
                    input, optimizationProperties, greedyResult.filterResult().bottlenecks());
            return new OptimizationResult(
                    false,
                    algorithm == PlanningAlgorithm.AUTO ? PlanningAlgorithm.OPTIMIZED : algorithm,
                    SolverStatus.INFEASIBLE,
                    optimizationProperties.algorithmVersion(),
                    null,
                    null,
                    null,
                    runtimeMs,
                    built.candidateCount(),
                    built.variableCount(),
                    inputHash,
                    greedyCostPaise,
                    List.of(),
                    null,
                    diagnosis,
                    greedyResult.filterResult(),
                    greedyResult.recipeScores(),
                    greedyResult.priceSnapshot(),
                    greedyResult.householdServings(),
                    seed);
        }

        // Reserve remaining time inside timeLimitSeconds for C++ solver after Java model assembly
        double modelBuildSec = Math.max(0.0, (System.nanoTime() - startNanos) / 1_000_000_000.0);
        double remainingLimit = Math.max(1.0, optimizationProperties.timeLimitSeconds() - modelBuildSec);
        OptimizationProperties effectiveProps = new OptimizationProperties(
                optimizationProperties.algorithmVersion(),
                optimizationProperties.maxCandidatesPerRole(),
                remainingLimit,
                optimizationProperties.numWorkers(),
                seed != null ? seed.intValue() : optimizationProperties.randomSeed(),
                optimizationProperties.minDistinctRecipesPerRole(),
                optimizationProperties.minDistinctCuisines(),
                optimizationProperties.defaultDailyCookCapMin(),
                optimizationProperties.nutrition(),
                optimizationProperties.weights());

        CpSolver solver = createSolver(effectiveProps);
        CpSolverStatus status = solver.solve(built.model());

        // If strict variety blocked a valid greedy-compatible tighter budget solution, relax hard variety once
        if (status == CpSolverStatus.INFEASIBLE && greedyResult.feasible()) {
            BuiltModel relaxedVar = modelBuilder.buildModel(
                    input, effectiveProps, ModelBuildOptions.relaxedVarietyOnly());
            if (!relaxedVar.hasUnfillableSlots() && relaxedVar.model() != null) {
                CpSolver relaxedSolver = createSolver(effectiveProps);
                CpSolverStatus relaxedStatus = relaxedSolver.solve(relaxedVar.model());
                if (relaxedStatus == CpSolverStatus.OPTIMAL || relaxedStatus == CpSolverStatus.FEASIBLE) {
                    built = relaxedVar;
                    solver = relaxedSolver;
                    status = relaxedStatus;
                }
            }
        }

        SolverStatus mappedStatus = SolverStatus.fromCpSat(status);
        long runtimeMs = (System.nanoTime() - startNanos) / 1_000_000L;

        if (mappedStatus == SolverStatus.OPTIMAL || mappedStatus == SolverStatus.FEASIBLE) {
            List<GreedyPlanner.PlannedSlotEntry> entries = modelBuilder.extractEntries(
                    built, solver, input.householdServings());

            try {
                List<MealPlanItem> itemsForVerification = entries.stream()
                        .map(e -> new MealPlanItem(
                                null, e.date(), e.slot(), e.role(), e.recipe(), e.servings(), e.leftover()))
                        .toList();
                planVerifier.verifyOrThrow(household.getId(), itemsForVerification, overrides);

                Map<Long, PlanningPriceResponse> priceSnapshot = new LinkedHashMap<>(greedyResult.priceSnapshot());
                GroceryEngine.GroceryPlanResult grocery = computeGrocery(
                        entries,
                        greedyResult.filterResult().linesByRecipeId(),
                        alreadyHaveGrams,
                        locationId,
                        asOfDate,
                        priceSnapshot);

                double objVal = solver.objectiveValue();
                double bestBound = solver.bestObjectiveBound();
                Double gapPct = mappedStatus == SolverStatus.OPTIMAL
                        ? 0.0
                        : Math.max(0.0, (bestBound - objVal) / Math.max(1.0, Math.abs(objVal)) * 100.0);

                return new OptimizationResult(
                        true,
                        PlanningAlgorithm.OPTIMIZED,
                        mappedStatus,
                        optimizationProperties.algorithmVersion(),
                        objVal,
                        bestBound,
                        Math.round(gapPct * 100.0) / 100.0,
                        runtimeMs,
                        built.candidateCount(),
                        built.variableCount(),
                        inputHash,
                        greedyCostPaise,
                        entries,
                        grocery,
                        null,
                        greedyResult.filterResult(),
                        greedyResult.recipeScores(),
                        priceSnapshot,
                        input.householdServings(),
                        seed);
            } catch (PlanVerificationException ex) {
                // Non-negotiable safety invariant: reject unverified output and log defect
                log.error("CRITICAL DEFECT: PlanVerifier rejected CP-SAT output for householdId={}: {}",
                        household.getId(), ex.getMessage());
                if (algorithm == PlanningAlgorithm.AUTO && greedyResult.feasible()) {
                    return buildGreedyFallback(
                            input, greedyResult, built, mappedStatus, runtimeMs, inputHash, greedyCostPaise, seed);
                }
                throw ex;
            }
        }

        // Timeout/UNKNOWN or strict INFEASIBLE when greedy succeeded under AUTO -> fallback cleanly
        if (algorithm == PlanningAlgorithm.AUTO && greedyResult.feasible()) {
            log.warn("CP-SAT status={} for householdId={}, falling back to GreedyPlanner",
                    mappedStatus, household.getId());
            return buildGreedyFallback(
                    input, greedyResult, built, SolverStatus.GREEDY_FALLBACK, runtimeMs, inputHash, greedyCostPaise, seed);
        }

        // True infeasible -> diagnose exact shortfall and binding constraints
        InfeasibilityDiagnosis diagnosis = infeasibilityDiagnoser.diagnose(
                input, effectiveProps, greedyResult.filterResult().bottlenecks());

        return new OptimizationResult(
                false,
                PlanningAlgorithm.OPTIMIZED,
                mappedStatus == SolverStatus.UNKNOWN ? SolverStatus.INFEASIBLE : mappedStatus,
                optimizationProperties.algorithmVersion(),
                null,
                null,
                null,
                runtimeMs,
                built.candidateCount(),
                built.variableCount(),
                inputHash,
                greedyCostPaise,
                List.of(),
                null,
                diagnosis,
                greedyResult.filterResult(),
                greedyResult.recipeScores(),
                greedyResult.priceSnapshot(),
                input.householdServings(),
                seed);
    }

    private OptimizationResult buildGreedyFallback(
            OptimizationInput input,
            GreedyPlanner.GreedyPlanResult greedyResult,
            BuiltModel built,
            SolverStatus status,
            long runtimeMs,
            String inputHash,
            Long greedyCostPaise,
            Long seed) {
        double fallbackObj = modelBuilder.computeSelectionObjective(
                input, greedyResult.entries(), optimizationProperties);
        return new OptimizationResult(
                true,
                PlanningAlgorithm.GREEDY_FALLBACK,
                status,
                optimizationProperties.algorithmVersion(),
                fallbackObj,
                fallbackObj,
                0.0,
                runtimeMs,
                built.candidateCount(),
                built.variableCount(),
                inputHash,
                greedyCostPaise,
                greedyResult.entries(),
                greedyResult.grocery(),
                null,
                greedyResult.filterResult(),
                greedyResult.recipeScores(),
                greedyResult.priceSnapshot(),
                input.householdServings(),
                seed);
    }

    private OptimizationResult infeasibleFromGreedy(
            GreedyPlanner.GreedyPlanResult greedyResult,
            PlanningAlgorithm algorithm,
            SolverStatus status,
            String version,
            long runtimeMs,
            OptimizationInput input,
            String inputHash,
            Long seed) {
        List<String> binding = greedyResult.unfillableSlots().isEmpty()
                ? List.of("window_budget")
                : List.of("missing_eligible_recipes");
        InfeasibilityDiagnosis diagnosis = new InfeasibilityDiagnosis(
                greedyResult.shortfallPaise(),
                greedyResult.unfillableSlots(),
                greedyResult.bottlenecks(),
                binding,
                greedyResult.suggestedFixes());
        return new OptimizationResult(
                false,
                algorithm,
                status,
                version,
                null,
                null,
                null,
                runtimeMs,
                input.candidates().size(),
                0,
                inputHash,
                null,
                List.of(),
                null,
                diagnosis,
                greedyResult.filterResult(),
                greedyResult.recipeScores(),
                greedyResult.priceSnapshot(),
                greedyResult.householdServings(),
                seed);
    }

    private OptimizationInput buildOptimizationInput(
            Household household,
            LocalDate startDate,
            LocalDate endDate,
            List<MealType> requestedSlots,
            Map<Long, BigDecimal> alreadyHaveGrams,
            Long locationId,
            LocalDate asOfDate,
            BudgetLedgerService.WindowBudgetAllowance budgetAllowance,
            GreedyPlanner.GreedyPlanResult greedyResult) {
        RuleEngine.FilterResult filtered = greedyResult.filterResult();
        List<HouseholdMember> members = memberRepository.findAllByHouseholdIdOrderByIdAsc(household.getId());
        BigDecimal householdServings = servingsCalculator.computeHouseholdServings(members);
        BigDecimal twoServings = householdServings.multiply(BigDecimal.valueOf(2));

        List<MealType> orderedSlots = requestedSlots.stream()
                .distinct()
                .sorted(Comparator.comparingInt(Enum::ordinal))
                .toList();

        Map<MealType, List<MealTemplate>> templatesBySlot = new EnumMap<>(MealType.class);
        for (MealType slot : orderedSlots) {
            List<MealTemplate> slotTemplates = templateRepository.findAllBySlotOrderByPositionAsc(slot);
            if (!slotTemplates.isEmpty()) {
                templatesBySlot.put(slot, slotTemplates);
            }
        }

        int windowDays = (int) (ChronoUnit.DAYS.between(startDate, endDate) + 1L);
        List<SlotDayRole> slots = new ArrayList<>();
        Map<LocalDate, Integer> dayIndexByDate = new HashMap<>();
        for (int d = 0; d < windowDays; d++) {
            LocalDate date = startDate.plusDays(d);
            dayIndexByDate.put(date, d);
            for (MealType slot : orderedSlots) {
                for (MealTemplate template : templatesBySlot.getOrDefault(slot, List.of())) {
                    slots.add(new SlotDayRole(d, date, slot, template.getRole(), template.isRequired()));
                }
            }
        }

        Map<Long, Integer> scores = greedyResult.recipeScores() != null
                ? greedyResult.recipeScores()
                : recipeScorer.scoreAll(
                        filtered.eligibleRecipes(),
                        filtered.linesByRecipeId(),
                        filtered.effectiveConstraints(),
                        filtered.nonStrictDislikedIngredientIds());

        Set<Long> greedyRecipeIds = new HashSet<>();
        Map<SlotKey, Long> greedyHintRecipeIds = new LinkedHashMap<>();
        Set<DayRoleKey> greedyLeftoverKeys = new HashSet<>();
        if (greedyResult.feasible()) {
            for (GreedyPlanner.PlannedSlotEntry entry : greedyResult.entries()) {
                greedyRecipeIds.add(entry.recipe().getId());
                Integer dIdx = dayIndexByDate.get(entry.date());
                if (dIdx != null) {
                    greedyHintRecipeIds.put(new SlotKey(dIdx, entry.slot(), entry.role()), entry.recipe().getId());
                    if (entry.leftover()) {
                        greedyLeftoverKeys.add(new DayRoleKey(dIdx, entry.role()));
                    }
                }
            }
        }

        Map<Long, PlanningPriceResponse> priceCache = new LinkedHashMap<>(
                greedyResult.priceSnapshot() != null ? greedyResult.priceSnapshot() : Map.of());

        // Precompute marginal costs for deterministic candidate capping tie-breaks
        Map<Long, Long> marginalCostByRecipe = new HashMap<>();
        for (Recipe r : filtered.eligibleRecipes()) {
            List<RecipeIngredient> lines = filtered.linesByRecipeId().getOrDefault(r.getId(), List.of());
            marginalCostByRecipe.put(r.getId(), estimateMealCostPaise(
                    r, lines, householdServings, locationId, asOfDate, priceCache));
        }

        // Cap candidates to top K per role while always keeping greedy picks
        int capK = optimizationProperties.maxCandidatesPerRole();
        Map<RecipeRole, List<Recipe>> byRole = new EnumMap<>(RecipeRole.class);
        for (Recipe r : filtered.eligibleRecipes()) {
            byRole.computeIfAbsent(r.getRole(), k -> new ArrayList<>()).add(r);
        }

        List<Recipe> cappedRecipes = new ArrayList<>();
        Set<Long> keptIds = new LinkedHashSet<>();
        for (Map.Entry<RecipeRole, List<Recipe>> entry : byRole.entrySet()) {
            List<Recipe> sorted = entry.getValue().stream()
                    .sorted(Comparator
                            .comparingInt((Recipe r) -> scores.getOrDefault(r.getId(), 0))
                            .reversed()
                            .thenComparingLong(r -> marginalCostByRecipe.getOrDefault(r.getId(), Long.MAX_VALUE))
                            .thenComparingLong(Recipe::getId))
                    .toList();
            for (int i = 0; i < sorted.size(); i++) {
                Recipe r = sorted.get(i);
                if (i < capK || greedyRecipeIds.contains(r.getId())) {
                    if (keptIds.add(r.getId())) {
                        cappedRecipes.add(r);
                    }
                }
            }
        }

        Map<Long, Ingredient> referencedIngredients = new LinkedHashMap<>();
        List<CandidateRecipe> candidates = new ArrayList<>(cappedRecipes.size());

        for (Recipe r : cappedRecipes) {
            List<RecipeIngredient> allLines = filtered.linesByRecipeId().getOrDefault(r.getId(), List.of());
            List<RecipeIngredient> activeLines = allLines.stream().filter(l -> !l.isOptional()).toList();
            if (activeLines.isEmpty()) {
                activeLines = allLines;
            }

            Map<Long, Integer> mealGrams = new LinkedHashMap<>();
            Map<Long, Integer> leftoverSaving = new LinkedHashMap<>();
            boolean canLeftover = r.isBatchFriendly() && r.isLeftoverOk();

            for (RecipeIngredient line : activeLines) {
                Ingredient ing = line.getIngredient();
                referencedIngredients.putIfAbsent(ing.getId(), ing);

                BigDecimal oneMealDec = GroceryEngine.scaleQuantity(
                        line.getQtyG(),
                        r.getBaseServings(),
                        householdServings,
                        line.getScalingType(),
                        planningProperties.sublinearExponent());
                int oneMealG = ceilGrams(oneMealDec);
                mealGrams.merge(ing.getId(), oneMealG, Integer::sum);

                if (canLeftover) {
                    BigDecimal twoMealDec = GroceryEngine.scaleQuantity(
                            line.getQtyG(),
                            r.getBaseServings(),
                            twoServings,
                            line.getScalingType(),
                            planningProperties.sublinearExponent());
                    int twoMealG = ceilGrams(twoMealDec);
                    int saving = Math.max(0, 2 * oneMealG - twoMealG);
                    if (saving > 0) {
                        leftoverSaving.merge(ing.getId(), saving, Integer::sum);
                    }
                }
            }

            int mealKcal = 0;
            int mealProteinG = 0;
            if (optimizationProperties.nutrition().enabled()) {
                RecipeNutritionService.RecipeNutritionSummary nutritionSummary =
                        nutritionService.computePerServing(r, allLines);
                for (RecipeNutritionService.NutrientValue amt : nutritionSummary.perServingNutrients()) {
                    if ("ENERC_KCAL".equalsIgnoreCase(amt.code()) || "energy_kcal".equalsIgnoreCase(amt.code())) {
                        mealKcal = (int) Math.round(amt.perServingAmount().doubleValue()
                                * householdServings.doubleValue());
                    } else if ("PROCNT".equalsIgnoreCase(amt.code()) || "protein_g".equalsIgnoreCase(amt.code())) {
                        mealProteinG = (int) Math.round(amt.perServingAmount().doubleValue()
                                * householdServings.doubleValue());
                    }
                }
            }

            candidates.add(new CandidateRecipe(
                    r.getId(),
                    r.getSlug(),
                    r.getName(),
                    r.getRole(),
                    Set.copyOf(r.getMealTypes()),
                    r.getCuisine(),
                    r.getCookMin(),
                    scores.getOrDefault(r.getId(), 0),
                    r.isBatchFriendly(),
                    r.isLeftoverOk(),
                    mealKcal,
                    mealProteinG,
                    mealGrams,
                    leftoverSaving,
                    r));
        }

        List<IngredientSpec> ingredients = new ArrayList<>(referencedIngredients.size());
        for (Ingredient ing : referencedIngredients.values()) {
            PlanningPriceResponse price = priceCache.computeIfAbsent(
                    ing.getId(), id -> priceService.getPlanningPrice(id, locationId, asOfDate));
            int unitPaisePerKg = GroceryEngine.resolveConservativePaisePerKg(price);
            int haveG = alreadyHaveGrams != null && alreadyHaveGrams.containsKey(ing.getId())
                    ? Math.max(0, alreadyHaveGrams.get(ing.getId()).setScale(0, RoundingMode.FLOOR).intValue())
                    : 0;

            List<PackageOption> pkgOpts = List.of();
            if (!ing.isStaple()) {
                List<GroceryEngine.PackageSpec> specs = groceryEngine.resolvePackageSpecs(ing, asOfDate);
                List<PackageOption> list = new ArrayList<>(specs.size());
                boolean multi = specs.size() > 1;
                for (GroceryEngine.PackageSpec spec : specs) {
                    int cost = (multi && spec.observedPackPricePaise() != null)
                            ? spec.observedPackPricePaise()
                            : BigDecimal.valueOf(spec.packageSizeG())
                                    .multiply(BigDecimal.valueOf(unitPaisePerKg))
                                    .divide(BigDecimal.valueOf(1_000), 0, RoundingMode.HALF_UP)
                                    .intValueExact();
                    list.add(new PackageOption(spec.packageSizeG(), cost));
                }
                pkgOpts = list;
            }

            ingredients.add(new IngredientSpec(
                    ing.getId(),
                    ing.getName(),
                    ing.isStaple(),
                    ing.isPerishable(),
                    unitPaisePerKg,
                    haveG,
                    pkgOpts));
        }

        return new OptimizationInput(
                household.getId(),
                windowDays,
                householdServings,
                slots,
                candidates,
                ingredients,
                filtered.effectiveConstraints().maxRepeatsPerWindow(),
                optimizationProperties.defaultDailyCookCapMin(),
                budgetAllowance.freshBudgetPaise(),
                budgetAllowance.staplesBudgetPaise(),
                budgetAllowance.totalBudgetPaise(),
                optimizationProperties.minDistinctRecipesPerRole(),
                optimizationProperties.minDistinctCuisines(),
                greedyHintRecipeIds,
                greedyLeftoverKeys);
    }

    private long estimateMealCostPaise(
            Recipe r,
            List<RecipeIngredient> lines,
            BigDecimal targetServings,
            Long locationId,
            LocalDate asOfDate,
            Map<Long, PlanningPriceResponse> priceCache) {
        List<RecipeIngredient> active = lines.stream().filter(l -> !l.isOptional()).toList();
        if (active.isEmpty()) {
            active = lines;
        }
        long sum = 0L;
        for (RecipeIngredient line : active) {
            BigDecimal g = GroceryEngine.scaleQuantity(
                    line.getQtyG(), r.getBaseServings(), targetServings,
                    line.getScalingType(), planningProperties.sublinearExponent());
            PlanningPriceResponse p = priceCache.computeIfAbsent(
                    line.getIngredient().getId(), id -> priceService.getPlanningPrice(id, locationId, asOfDate));
            int perKg = GroceryEngine.resolveConservativePaisePerKg(p);
            sum += g.multiply(BigDecimal.valueOf(perKg))
                    .divide(BigDecimal.valueOf(1_000), 0, RoundingMode.HALF_UP)
                    .longValueExact();
        }
        return sum;
    }

    private GroceryEngine.GroceryPlanResult computeGrocery(
            List<GreedyPlanner.PlannedSlotEntry> entries,
            Map<Long, List<RecipeIngredient>> linesByRecipeId,
            Map<Long, BigDecimal> alreadyHaveGrams,
            Long locationId,
            LocalDate asOfDate,
            Map<Long, PlanningPriceResponse> priceCache) {
        List<GroceryEngine.PlannedRecipeServings> meals = entries.stream()
                .map(e -> new GroceryEngine.PlannedRecipeServings(
                        e.recipe(),
                        e.servings(),
                        linesByRecipeId.getOrDefault(e.recipe().getId(), List.of()),
                        e.leftover()))
                .toList();
        return groceryEngine.computeGroceryList(meals, alreadyHaveGrams, locationId, asOfDate, priceCache);
    }

    private static CpSolver createSolver(OptimizationProperties props) {
        CpSolver solver = new CpSolver();
        solver.getParameters().setMaxTimeInSeconds(props.timeLimitSeconds());
        solver.getParameters().setNumWorkers(props.numWorkers());
        solver.getParameters().setRandomSeed(props.randomSeed());
        return solver;
    }

    private static int ceilGrams(BigDecimal dec) {
        if (dec == null || dec.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        return dec.setScale(0, RoundingMode.CEILING).intValueExact();
    }

    static String computeInputHash(
            OptimizationInput input,
            Long seed,
            OptimizationProperties props) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            StringBuilder sb = new StringBuilder();
            sb.append("hh=").append(input.householdId())
                    .append("|days=").append(input.windowDays())
                    .append("|srv=").append(input.householdServings())
                    .append("|fb=").append(input.freshBudgetPaise())
                    .append("|sb=").append(input.staplesBudgetPaise())
                    .append("|tb=").append(input.totalBudgetPaise())
                    .append("|rep=").append(input.maxRepeatsPerWindow())
                    .append("|cap=").append(input.dailyCookCapMin())
                    .append("|seed=").append(seed)
                    .append("|ver=").append(props.algorithmVersion());
            input.slots().stream()
                    .sorted(Comparator.comparingInt(SlotDayRole::dayIndex)
                            .thenComparing(s -> s.slot().name())
                            .thenComparing(s -> s.role().name()))
                    .forEach(s -> sb.append(";S:").append(s.dayIndex()).append(',')
                            .append(s.slot()).append(',').append(s.role()).append(',').append(s.required()));
            input.candidates().stream()
                    .sorted(Comparator.comparingLong(CandidateRecipe::recipeId))
                    .forEach(c -> sb.append(";C:").append(c.recipeId()).append(',').append(c.score()));
            input.ingredients().stream()
                    .sorted(Comparator.comparingLong(IngredientSpec::ingredientId))
                    .forEach(i -> sb.append(";I:").append(i.ingredientId()).append(',')
                            .append(i.unitPaisePerKg()).append(',').append(i.alreadyHaveGrams()));
            byte[] digest = md.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }
}
