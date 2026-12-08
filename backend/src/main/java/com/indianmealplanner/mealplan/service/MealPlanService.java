package com.indianmealplanner.mealplan.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.common.error.ConflictException;
import com.indianmealplanner.common.error.ForbiddenAccessException;
import com.indianmealplanner.common.error.ResourceNotFoundException;
import com.indianmealplanner.dietary.model.HouseholdPreferences;
import com.indianmealplanner.dietary.repository.HouseholdPreferencesRepository;
import com.indianmealplanner.dietary.service.PlanVerifier;
import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.grocery.model.GroceryItem;
import com.indianmealplanner.grocery.repository.GroceryItemRepository;
import com.indianmealplanner.grocery.service.GroceryEngine;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.service.HouseholdService;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.service.IngredientQueryService;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.mealplan.dto.ConfirmShoppingRequest;
import com.indianmealplanner.mealplan.dto.GenerateMealPlanRequest;
import com.indianmealplanner.mealplan.dto.GroceryListResponse;
import com.indianmealplanner.mealplan.dto.MealPlanResponse;
import com.indianmealplanner.mealplan.dto.MealPlanSummaryResponse;
import com.indianmealplanner.mealplan.dto.SwapCandidatesResponse;
import com.indianmealplanner.mealplan.dto.SwapMealRequest;
import com.indianmealplanner.mealplan.model.MealPlan;
import com.indianmealplanner.mealplan.model.MealPlanItem;
import com.indianmealplanner.mealplan.model.MealPlanStatus;
import com.indianmealplanner.mealplan.repository.MealPlanItemRepository;
import com.indianmealplanner.mealplan.repository.MealPlanRepository;
import com.indianmealplanner.optimization.model.OptimizationRun;
import com.indianmealplanner.optimization.model.PlanningAlgorithm;
import com.indianmealplanner.optimization.repository.OptimizationRunRepository;
import com.indianmealplanner.optimization.service.OptimizationResult;
import com.indianmealplanner.optimization.service.PlanSolver;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.model.Location;
import com.indianmealplanner.pricing.model.PlanningPriceSource;
import com.indianmealplanner.pricing.service.LocationService;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates meal plan generation, safety verification, deterministic snapshots, swaps, and ledger commits.
 */
@Service
@Transactional(readOnly = true)
public class MealPlanService {

    private final HouseholdService householdService;
    private final HouseholdPreferencesRepository preferencesRepository;
    private final IngredientQueryService ingredientQueryService;
    private final LocationService locationService;
    private final BudgetLedgerService budgetLedgerService;
    private final PlanSolver planSolver;
    private final GroceryEngine groceryEngine;
    private final RuleEngine ruleEngine;
    private final RecipeScorer recipeScorer;
    private final PlanVerifier planVerifier;
    private final MealPlanRepository mealPlanRepository;
    private final MealPlanItemRepository mealPlanItemRepository;
    private final GroceryItemRepository groceryItemRepository;
    private final OptimizationRunRepository optimizationRunRepository;
    private final PlanningProperties planningProperties;
    private final ObjectMapper canonicalMapper;
    private final Clock clock;

    public MealPlanService(
            HouseholdService householdService,
            HouseholdPreferencesRepository preferencesRepository,
            IngredientQueryService ingredientQueryService,
            LocationService locationService,
            BudgetLedgerService budgetLedgerService,
            PlanSolver planSolver,
            GroceryEngine groceryEngine,
            RuleEngine ruleEngine,
            RecipeScorer recipeScorer,
            PlanVerifier planVerifier,
            MealPlanRepository mealPlanRepository,
            MealPlanItemRepository mealPlanItemRepository,
            GroceryItemRepository groceryItemRepository,
            OptimizationRunRepository optimizationRunRepository,
            PlanningProperties planningProperties,
            ObjectMapper objectMapper,
            Clock clock) {
        this.householdService = householdService;
        this.preferencesRepository = preferencesRepository;
        this.ingredientQueryService = ingredientQueryService;
        this.locationService = locationService;
        this.budgetLedgerService = budgetLedgerService;
        this.planSolver = planSolver;
        this.groceryEngine = groceryEngine;
        this.ruleEngine = ruleEngine;
        this.recipeScorer = recipeScorer;
        this.planVerifier = planVerifier;
        this.mealPlanRepository = mealPlanRepository;
        this.mealPlanItemRepository = mealPlanItemRepository;
        this.groceryItemRepository = groceryItemRepository;
        this.optimizationRunRepository = optimizationRunRepository;
        this.planningProperties = planningProperties;
        this.canonicalMapper = objectMapper.copy()
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
        this.clock = clock;
    }

    @Transactional
    public MealPlanResponse generate(Long currentUserId, GenerateMealPlanRequest request) {
        Household household = householdService.requireAccessibleHousehold(request.householdId(), currentUserId);
        BudgetLedgerService.validateWindow(request.startDate(), request.endDate());

        Long locationId = locationService.resolveQueryLocation(request.location())
                .map(Location::getId)
                .orElse(null);
        LocalDate asOfDate = request.asOfDate() != null ? request.asOfDate() : LocalDate.now(clock);

        List<MealType> slots = resolveSlots(household.getId(), request.slots());
        RuleEngine.PlanningConstraints overrides = toRuleOverrides(request.constraints());
        Map<Long, BigDecimal> alreadyHave = resolveAlreadyHave(request.alreadyHave());

        BudgetLedgerService.WindowBudgetAllowance allowance = budgetLedgerService.computeWindowBudget(
                household.getId(), request.startDate(), request.endDate());

        OptimizationResult result = planSolver.solve(
                household,
                request.startDate(),
                request.endDate(),
                slots,
                overrides,
                alreadyHave,
                locationId,
                asOfDate,
                allowance,
                request.seed(),
                request.algorithm());

        OptimizationTelemetry optTelemetry = new OptimizationTelemetry(
                result.algorithmUsed(),
                result.solverStatus().name(),
                result.objectiveValue(),
                result.gapPercent(),
                result.runtimeMs(),
                result.greedyCostPaise());

        if (!result.feasible()) {
            OptimizationResult.InfeasibilityDiagnosis diag = result.diagnosis();
            MealPlanResponse.InfeasibilityReport infeasibility = new MealPlanResponse.InfeasibilityReport(
                    diag.shortfallPaise(),
                    BigDecimal.valueOf(diag.shortfallPaise()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP),
                    diag.unfillableSlots(),
                    diag.bottlenecks(),
                    diag.bindingConstraints(),
                    diag.suggestedFixes());

            String snapshot = serializeSnapshot(
                    result.filterResult().effectiveConstraints(),
                    asOfDate,
                    locationId,
                    alreadyHave,
                    allowance,
                    List.of(),
                    Map.of(),
                    result.priceSnapshot(),
                    infeasibility,
                    result.householdServings(),
                    result.seed(),
                    result.algorithmVersion(),
                    optTelemetry);

            MealPlan infeasiblePlan = mealPlanRepository.save(new MealPlan(
                    household,
                    request.startDate(),
                    request.endDate(),
                    allowance.totalBudgetPaise(),
                    allowance.freshBudgetPaise(),
                    0L,
                    0L,
                    0L,
                    0L,
                    MealPlanStatus.INFEASIBLE,
                    result.algorithmVersion(),
                    snapshot));

            recordOptimizationRun(infeasiblePlan, household, result, null);

            return toResponse(infeasiblePlan, List.of(), diag.bottlenecks(), infeasibility, optTelemetry);
        }

        GroceryEngine.GroceryPlanResult grocery = result.grocery();
        String snapshot = serializeSnapshot(
                result.filterResult().effectiveConstraints(),
                asOfDate,
                locationId,
                alreadyHave,
                allowance,
                result.entries().stream()
                        .map(e -> new MealPlanItem(
                                null, e.date(), e.slot(), e.role(), e.recipe(), e.servings(), e.leftover()))
                        .toList(),
                result.filterResult().linesByRecipeId(),
                result.priceSnapshot(),
                null,
                result.householdServings(),
                result.seed(),
                result.algorithmVersion(),
                optTelemetry);

        MealPlan plan = mealPlanRepository.save(new MealPlan(
                household,
                request.startDate(),
                request.endDate(),
                allowance.totalBudgetPaise(),
                allowance.freshBudgetPaise(),
                grocery.totalConsumptionCostPaise(),
                grocery.freshConsumptionCostPaise(),
                grocery.staplesConsumptionCostPaise(),
                grocery.totalPurchaseCostPaise(),
                MealPlanStatus.DRAFT,
                result.algorithmVersion(),
                snapshot));

        List<MealPlanItem> savedItems = new ArrayList<>();
        for (GreedyPlanner.PlannedSlotEntry entry : result.entries()) {
            savedItems.add(mealPlanItemRepository.save(new MealPlanItem(
                    plan, entry.date(), entry.slot(), entry.role(), entry.recipe(), entry.servings(), entry.leftover())));
        }

        persistGroceryLines(plan, grocery);
        recordOptimizationRun(plan, household, result, grocery.totalConsumptionCostPaise());

        return toResponse(plan, savedItems, result.filterResult().bottlenecks(), null, optTelemetry);
    }

    public MealPlanResponse getMealPlan(Long currentUserId, Long planId) {
        MealPlan plan = requireAccessiblePlan(currentUserId, planId);
        List<MealPlanItem> items = mealPlanItemRepository.findAllByPlanIdWithRecipe(planId);
        MealPlanResponse.InfeasibilityReport infeasibility = extractInfeasibilityFromSnapshot(plan);
        return toResponse(plan, items, List.of(), infeasibility, extractTelemetry(plan));
    }

    public List<MealPlanSummaryResponse> listMealPlans(Long currentUserId, Long householdId, YearMonth month) {
        householdService.requireAccessibleHousehold(householdId, currentUserId);
        List<MealPlan> plans = month == null
                ? mealPlanRepository.findAllActiveByHouseholdId(householdId)
                : mealPlanRepository.findActiveByHouseholdIdOverlappingMonth(
                        householdId, month.atDay(1), month.atEndOfMonth());
        return plans.stream()
                .map(p -> new MealPlanSummaryResponse(
                        p.getId(),
                        p.getHousehold().getId(),
                        p.getStartDate(),
                        p.getEndDate(),
                        p.getStatus(),
                        p.getAlgorithmVersion(),
                        p.getWindowBudgetPaise(),
                        p.getFreshBudgetPaise(),
                        p.getEstCostPaise(),
                        p.getFreshCostPaise(),
                        p.getStaplesCostPaise(),
                        p.getPurchaseCostPaise(),
                        p.getCreatedAt()))
                .toList();
    }

    public SwapCandidatesResponse getSwapCandidates(Long currentUserId, Long planId, Long itemId) {
        MealPlan plan = requireAccessiblePlan(currentUserId, planId);
        if (plan.getStatus() != MealPlanStatus.DRAFT && plan.getStatus() != MealPlanStatus.SAVED) {
            throw new ConflictException("Swap candidates are unavailable for plan status " + plan.getStatus());
        }

        List<MealPlanItem> items = mealPlanItemRepository.findAllByPlanIdWithRecipe(planId);
        MealPlanItem targetItem = items.stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Meal plan item " + itemId + " not found in plan " + planId));

        SnapshotContext ctx = readSnapshotContext(plan.getSnapshotJson());
        RuleEngine.FilterResult filtered = ruleEngine.evaluateForVerifiedHousehold(
                plan.getHousehold(), ctx.constraints());
        Map<Long, Integer> scores = recipeScorer.scoreAll(
                filtered.eligibleRecipes(),
                filtered.linesByRecipeId(),
                filtered.effectiveConstraints(),
                filtered.nonStrictDislikedIngredientIds());

        List<Recipe> alternatives = filtered.eligibleRecipes().stream()
                .filter(r -> !r.getId().equals(targetItem.getRecipe().getId()))
                .filter(r -> r.getRole() == targetItem.getRole() && r.getMealTypes().contains(targetItem.getSlot()))
                .toList();

        long freshBudgetCap = plan.getFreshBudgetPaise();
        long totalBudgetCap = plan.getWindowBudgetPaise();
        if (plan.getStatus() == MealPlanStatus.SAVED) {
            BudgetLedgerService.WindowBudgetAllowance remAllowance = budgetLedgerService.computeWindowBudget(
                    plan.getHousehold().getId(), plan.getStartDate(), plan.getEndDate());
            freshBudgetCap = remAllowance.freshBudgetPaise() + plan.getFreshCostPaise();
            totalBudgetCap = remAllowance.totalBudgetPaise() + plan.getEstCostPaise();
        }

        Map<Long, PlanningPriceResponse> frozenPrices = new LinkedHashMap<>(extractSnapshotPrices(plan.getSnapshotJson()));
        List<SwapCandidatesResponse.SwapCandidateDto> candidates = new ArrayList<>();

        for (Recipe cand : alternatives) {
            List<MealPlanItem> simulatedItems = new ArrayList<>(items.size());
            for (MealPlanItem existing : items) {
                if (existing.getId().equals(targetItem.getId())) {
                    simulatedItems.add(new MealPlanItem(
                            null, existing.getPlanDate(), existing.getSlot(), existing.getRole(),
                            cand, existing.getServings(), false));
                } else {
                    boolean clearLeftover = targetItem.getSlot() == MealType.LUNCH
                            && (targetItem.getRole() == RecipeRole.DAL_OR_PROTEIN || targetItem.getRole() == RecipeRole.SABZI)
                            && existing.getPlanDate().equals(targetItem.getPlanDate())
                            && existing.getSlot() == MealType.DINNER
                            && existing.getRole() == targetItem.getRole()
                            && existing.isLeftover()
                            && existing.getRecipe().getId().equals(targetItem.getRecipe().getId());
                    simulatedItems.add(new MealPlanItem(
                            null, existing.getPlanDate(), existing.getSlot(), existing.getRole(),
                            existing.getRecipe(), existing.getServings(), existing.isLeftover() && !clearLeftover));
                }
            }

            if (!planVerifier.verify(plan.getHousehold().getId(), simulatedItems, ctx.constraints()).valid()) {
                continue;
            }

            List<GroceryEngine.PlannedRecipeServings> meals = simulatedItems.stream()
                    .map(i -> new GroceryEngine.PlannedRecipeServings(
                            i.getRecipe(),
                            i.getServings(),
                            filtered.linesByRecipeId().getOrDefault(i.getRecipe().getId(), List.of()),
                            i.isLeftover()))
                    .toList();
            Map<Long, PlanningPriceResponse> simPriceCache = new LinkedHashMap<>(frozenPrices);
            GroceryEngine.GroceryPlanResult simGrocery = groceryEngine.computeGroceryList(
                    meals, ctx.alreadyHaveGrams(), ctx.locationId(), ctx.asOfDate(), simPriceCache);

            long consDelta = simGrocery.totalConsumptionCostPaise() - plan.getEstCostPaise();
            long purchDelta = simGrocery.totalPurchaseCostPaise() - plan.getPurchaseCostPaise();
            long overFresh = Math.max(0L, simGrocery.freshConsumptionCostPaise() - freshBudgetCap);
            long overTotal = Math.max(0L, simGrocery.totalConsumptionCostPaise() - totalBudgetCap);
            long exceedsBy = Math.max(overFresh, overTotal);

            candidates.add(new SwapCandidatesResponse.SwapCandidateDto(
                    cand.getId(),
                    cand.getSlug(),
                    cand.getName(),
                    cand.getCuisine(),
                    cand.getPrepMin(),
                    cand.getCookMin(),
                    cand.getSpiceLevel(),
                    cand.isBatchFriendly(),
                    cand.isLeftoverOk(),
                    cand.isAllergenDataComplete(),
                    scores.getOrDefault(cand.getId(), 0),
                    simGrocery.totalConsumptionCostPaise(),
                    consDelta,
                    simGrocery.totalPurchaseCostPaise(),
                    purchDelta,
                    exceedsBy == 0L,
                    exceedsBy,
                    simGrocery.hasMissingPrices()));
        }

        candidates.sort(Comparator
                .comparing(SwapCandidatesResponse.SwapCandidateDto::withinBudget).reversed()
                .thenComparing(Comparator.comparingInt(SwapCandidatesResponse.SwapCandidateDto::preferenceScore).reversed())
                .thenComparingLong(SwapCandidatesResponse.SwapCandidateDto::costDeltaPaise)
                .thenComparingLong(SwapCandidatesResponse.SwapCandidateDto::recipeId));

        return new SwapCandidatesResponse(
                plan.getId(),
                targetItem.getId(),
                targetItem.getPlanDate(),
                targetItem.getSlot(),
                targetItem.getRole(),
                targetItem.getRecipe().getId(),
                targetItem.getRecipe().getName(),
                plan.getEstCostPaise(),
                plan.getPurchaseCostPaise(),
                candidates);
    }

    @Transactional
    public MealPlanResponse saveMealPlan(Long currentUserId, Long planId) {
        MealPlan plan = requireOwnedPlan(currentUserId, planId);
        if (plan.getStatus() != MealPlanStatus.DRAFT) {
            throw new ConflictException("Only DRAFT plans can be saved (current status: " + plan.getStatus() + ")");
        }

        List<MealPlanItem> items = mealPlanItemRepository.findAllByPlanIdWithRecipe(planId);
        SnapshotContext ctx = readSnapshotContext(plan.getSnapshotJson());
        planVerifier.verifyOrThrow(plan.getHousehold().getId(), items, ctx.constraints());

        plan.setStatus(MealPlanStatus.SAVED);
        mealPlanRepository.save(plan);
        budgetLedgerService.commitPlan(plan);
        optimizationRunRepository.markAcceptedByPlanId(planId);

        return toResponse(plan, items, List.of(), null, extractTelemetry(plan));
    }

    @Transactional
    public MealPlanResponse swapMealItem(Long currentUserId, Long planId, SwapMealRequest request) {
        MealPlan plan = requireOwnedPlan(currentUserId, planId);
        if (plan.getStatus() != MealPlanStatus.DRAFT && plan.getStatus() != MealPlanStatus.SAVED) {
            throw new ConflictException("Cannot swap items on plan with status " + plan.getStatus());
        }

        List<MealPlanItem> items = mealPlanItemRepository.findAllByPlanIdWithRecipe(planId);
        MealPlanItem targetItem = items.stream()
                .filter(i -> i.getId().equals(request.planItemId()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Meal plan item " + request.planItemId() + " not found in plan " + planId));

        SnapshotContext ctx = readSnapshotContext(plan.getSnapshotJson());
        RuleEngine.FilterResult filtered = ruleEngine.evaluateForVerifiedHousehold(
                plan.getHousehold(), ctx.constraints());

        Recipe replacement = chooseSwapReplacement(targetItem, request.preferredRecipeId(), filtered);

        Long previousRecipeId = targetItem.getRecipe().getId();
        targetItem.replaceRecipe(replacement, false);

        // If swapping a LUNCH batch item, any same-day dinner marked leftover from the old pot can no longer be leftover
        if (targetItem.getSlot() == MealType.LUNCH
                && (targetItem.getRole() == RecipeRole.DAL_OR_PROTEIN || targetItem.getRole() == RecipeRole.SABZI)) {
            for (MealPlanItem other : items) {
                if (!other.getId().equals(targetItem.getId())
                        && other.getPlanDate().equals(targetItem.getPlanDate())
                        && other.getSlot() == MealType.DINNER
                        && other.getRole() == targetItem.getRole()
                        && other.isLeftover()
                        && other.getRecipe().getId().equals(previousRecipeId)) {
                    other.replaceRecipe(other.getRecipe(), false);
                    mealPlanItemRepository.save(other);
                }
            }
        }

        planVerifier.verifyOrThrow(plan.getHousehold().getId(), items, ctx.constraints());

        List<GroceryEngine.PlannedRecipeServings> mealsForGrocery = items.stream()
                .map(i -> new GroceryEngine.PlannedRecipeServings(
                        i.getRecipe(),
                        i.getServings(),
                        filtered.linesByRecipeId().getOrDefault(i.getRecipe().getId(), List.of()),
                        i.isLeftover()))
                .toList();

        Map<Long, PlanningPriceResponse> priceSnapshot = new LinkedHashMap<>();
        GroceryEngine.GroceryPlanResult updatedGrocery = groceryEngine.computeGroceryList(
                mealsForGrocery,
                ctx.alreadyHaveGrams(),
                ctx.locationId(),
                ctx.asOfDate(),
                priceSnapshot);

        if (plan.getStatus() == MealPlanStatus.SAVED) {
            budgetLedgerService.reverseCommitments(plan);
            BudgetLedgerService.WindowBudgetAllowance allowance = budgetLedgerService.computeWindowBudget(
                    plan.getHousehold().getId(), plan.getStartDate(), plan.getEndDate());
            if (updatedGrocery.freshConsumptionCostPaise() > allowance.freshBudgetPaise()
                    || updatedGrocery.totalConsumptionCostPaise() > allowance.totalBudgetPaise()) {
                long shortfall = Math.max(
                        updatedGrocery.freshConsumptionCostPaise() - allowance.freshBudgetPaise(),
                        updatedGrocery.totalConsumptionCostPaise() - allowance.totalBudgetPaise());
                throw new ConflictException(
                        "Swap exceeds remaining window budget by " + shortfall + " paise");
            }
        }

        OptimizationTelemetry existingTelemetry = extractTelemetry(plan);
        String updatedSnapshot = serializeSnapshot(
                filtered.effectiveConstraints(),
                ctx.asOfDate(),
                ctx.locationId(),
                ctx.alreadyHaveGrams(),
                new BudgetLedgerService.WindowBudgetAllowance(
                        plan.getFreshBudgetPaise(), plan.getWindowBudgetPaise(), List.of()),
                items,
                filtered.linesByRecipeId(),
                priceSnapshot,
                null,
                ctx.householdServings(),
                ctx.seed(),
                plan.getAlgorithmVersion(),
                existingTelemetry);

        mealPlanItemRepository.save(targetItem);
        groceryItemRepository.deleteAllByPlanId(planId);
        groceryItemRepository.flush();
        persistGroceryLines(plan, updatedGrocery);

        plan.updateCostsAndSnapshot(
                updatedGrocery.totalConsumptionCostPaise(),
                updatedGrocery.freshConsumptionCostPaise(),
                updatedGrocery.staplesConsumptionCostPaise(),
                updatedGrocery.totalPurchaseCostPaise(),
                updatedSnapshot);
        mealPlanRepository.save(plan);

        if (plan.getStatus() == MealPlanStatus.SAVED) {
            budgetLedgerService.commitPlan(plan);
        }

        return toResponse(plan, items, filtered.bottlenecks(), null, existingTelemetry);
    }

    @Transactional
    public MealPlanResponse confirmShopping(Long currentUserId, Long planId, ConfirmShoppingRequest request) {
        MealPlan plan = requireOwnedPlan(currentUserId, planId);
        if (plan.getStatus() != MealPlanStatus.SAVED) {
            throw new ConflictException("Only SAVED plans can be confirmed as shopped");
        }
        Long actualSpent = request != null ? request.actualSpentPaise() : null;
        budgetLedgerService.confirmShopped(plan, actualSpent);
        plan.setStatus(MealPlanStatus.CONFIRMED_SHOPPED);
        mealPlanRepository.save(plan);
        List<MealPlanItem> items = mealPlanItemRepository.findAllByPlanIdWithRecipe(planId);
        return toResponse(plan, items, List.of(), null, extractTelemetry(plan));
    }

    @Transactional
    public void deleteMealPlan(Long currentUserId, Long planId) {
        MealPlan plan = requireOwnedPlan(currentUserId, planId);
        if (plan.getStatus() == MealPlanStatus.CONFIRMED_SHOPPED) {
            throw new ConflictException("Cannot delete a plan that has already been confirmed as shopped");
        }
        if (plan.getStatus() == MealPlanStatus.SAVED) {
            budgetLedgerService.reverseCommitments(plan);
        }
        plan.setStatus(MealPlanStatus.DELETED);
        mealPlanRepository.save(plan);
    }

    public GroceryListResponse getGroceryList(Long currentUserId, Long planId) {
        MealPlan plan = requireAccessiblePlan(currentUserId, planId);
        if (plan.getStatus() == MealPlanStatus.INFEASIBLE) {
            throw new ConflictException("INFEASIBLE plans do not have a grocery list");
        }
        Map<Long, PlanningPriceResponse> snapshotPrices = extractSnapshotPrices(plan.getSnapshotJson());
        List<GroceryItem> all = groceryItemRepository.findAllByPlanIdWithIngredient(planId);
        List<GroceryListResponse.GroceryItemDto> fresh = all.stream()
                .filter(g -> !g.isStaple())
                .map(g -> toGroceryDto(g, snapshotPrices.get(g.getIngredient().getId())))
                .toList();
        List<GroceryListResponse.GroceryItemDto> staples = all.stream()
                .filter(GroceryItem::isStaple)
                .map(g -> toGroceryDto(g, snapshotPrices.get(g.getIngredient().getId())))
                .toList();

        RangeTotals totals = computeGroceryRangeTotals(all, snapshotPrices);

        return new GroceryListResponse(
                plan.getId(),
                plan.getFreshCostPaise(),
                plan.getStaplesCostPaise(),
                plan.getEstCostPaise(),
                fresh.stream().mapToLong(GroceryListResponse.GroceryItemDto::purchaseCostPaise).sum(),
                staples.stream().mapToLong(GroceryListResponse.GroceryItemDto::purchaseCostPaise).sum(),
                plan.getPurchaseCostPaise(),
                totals.consLow(),
                totals.consHigh(),
                totals.purchLow(),
                totals.purchHigh(),
                totals.anyMissingPrice(),
                fresh,
                staples);
    }

    private Recipe chooseSwapReplacement(
            MealPlanItem targetItem,
            Long preferredRecipeId,
            RuleEngine.FilterResult filtered) {
        if (preferredRecipeId != null) {
            return filtered.eligibleRecipes().stream()
                    .filter(r -> r.getId().equals(preferredRecipeId))
                    .filter(r -> r.getRole() == targetItem.getRole() && r.getMealTypes().contains(targetItem.getSlot()))
                    .findFirst()
                    .orElseThrow(() -> new ForbiddenAccessException(
                            "Preferred recipe %d is missing, incompatible with %s/%s, or violates household diet/safety rules"
                                    .formatted(preferredRecipeId, targetItem.getSlot(), targetItem.getRole())));
        }

        Map<Long, Integer> scores = recipeScorer.scoreAll(
                filtered.eligibleRecipes(),
                filtered.linesByRecipeId(),
                filtered.effectiveConstraints(),
                filtered.nonStrictDislikedIngredientIds());

        return filtered.eligibleRecipes().stream()
                .filter(r -> !r.getId().equals(targetItem.getRecipe().getId()))
                .filter(r -> r.getRole() == targetItem.getRole() && r.getMealTypes().contains(targetItem.getSlot()))
                .min(Comparator
                        .comparingInt((Recipe r) -> scores.getOrDefault(r.getId(), 0))
                        .reversed()
                        .thenComparingLong(Recipe::getId))
                .orElseThrow(() -> new ConflictException(
                        "No alternative eligible recipe exists for %s/%s"
                                .formatted(targetItem.getSlot(), targetItem.getRole())));
    }

    private void persistGroceryLines(MealPlan plan, GroceryEngine.GroceryPlanResult grocery) {
        List<GroceryItem> entities = new ArrayList<>();
        for (GroceryEngine.GroceryLine line : grocery.lines()) {
            Ingredient ing = ingredientQueryService.getRequiredIngredient(line.ingredientId());
            entities.add(new GroceryItem(
                    plan,
                    ing,
                    line.qtyNeededG(),
                    line.alreadyHaveG(),
                    line.qtyToBuyG(),
                    line.packages(),
                    line.packageSizeG(),
                    line.purchaseCostPaise(),
                    line.consumptionCostPaise(),
                    line.confidence(),
                    line.staple(),
                    line.looseAssumed(),
                    line.excessPerishableWarning()));
        }
        groceryItemRepository.saveAll(entities);
    }

    private MealPlan requireAccessiblePlan(Long currentUserId, Long planId) {
        MealPlan plan = mealPlanRepository.findById(planId)
                .orElseThrow(() -> new ResourceNotFoundException("Meal plan not found: " + planId));
        householdService.requireAccessibleHousehold(plan.getHousehold().getId(), currentUserId);
        return plan;
    }

    private MealPlan requireOwnedPlan(Long currentUserId, Long planId) {
        MealPlan plan = mealPlanRepository.findById(planId)
                .orElseThrow(() -> new ResourceNotFoundException("Meal plan not found: " + planId));
        householdService.requireOwnedHousehold(plan.getHousehold().getId(), currentUserId);
        return plan;
    }

    private List<MealType> resolveSlots(Long householdId, List<MealType> requested) {
        if (requested != null && !requested.isEmpty()) {
            return requested;
        }
        HouseholdPreferences prefs = preferencesRepository.findById(householdId).orElse(null);
        if (prefs != null && !prefs.getPlannedSlots().isEmpty()) {
            return prefs.getPlannedSlots();
        }
        return List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER);
    }

    private Map<Long, BigDecimal> resolveAlreadyHave(List<GenerateMealPlanRequest.AlreadyHaveItem> items) {
        Map<Long, BigDecimal> map = new TreeMap<>();
        if (items == null) {
            return map;
        }
        for (GenerateMealPlanRequest.AlreadyHaveItem item : items) {
            ingredientQueryService.getRequiredIngredient(item.ingredientId());
            map.merge(item.ingredientId(), item.qtyG(), BigDecimal::add);
        }
        return map;
    }

    private static RuleEngine.PlanningConstraints toRuleOverrides(GenerateMealPlanRequest.ConstraintsOverride c) {
        if (c == null) {
            return null;
        }
        return new RuleEngine.PlanningConstraints(
                c.likedCuisines(), c.maxSpice(), c.maxCookMin(), c.equipment(), c.maxRepeatsPerWindow());
    }

    private void recordOptimizationRun(
            MealPlan plan,
            Household household,
            OptimizationResult result,
            Long finalCostPaise) {
        optimizationRunRepository.save(new OptimizationRun(
                plan,
                household,
                result.algorithmVersion(),
                result.inputHash(),
                result.candidateCount(),
                result.variableCount(),
                result.solverStatus().name(),
                result.objectiveValue(),
                result.bestBound(),
                result.runtimeMs(),
                finalCostPaise,
                result.greedyCostPaise(),
                false));
    }

    private String serializeSnapshot(
            RuleEngine.EffectiveConstraints constraints,
            LocalDate asOfDate,
            Long locationId,
            Map<Long, BigDecimal> alreadyHaveGrams,
            BudgetLedgerService.WindowBudgetAllowance allowance,
            List<MealPlanItem> items,
            Map<Long, List<RecipeIngredient>> linesByRecipeId,
            Map<Long, PlanningPriceResponse> priceSnapshot,
            MealPlanResponse.InfeasibilityReport infeasibility,
            BigDecimal householdServings,
            Long seed,
            String algorithmVersion,
            OptimizationTelemetry telemetry) {
        Map<String, Object> root = new TreeMap<>();
        root.put("algorithmVersion", algorithmVersion != null ? algorithmVersion : planningProperties.algorithmVersion());
        root.put("alreadyHaveGrams", new TreeMap<>(alreadyHaveGrams));
        root.put("asOfDate", asOfDate.toString());
        root.put("constraints", constraints);
        root.put("householdServings", householdServings);
        root.put("infeasibility", infeasibility);
        root.put("ledgerAllowance", Map.of(
                "freshBudgetPaise", allowance.freshBudgetPaise(),
                "totalBudgetPaise", allowance.totalBudgetPaise()));
        root.put("locationId", locationId);
        root.put("optimization", telemetry);
        root.put("seed", seed);

        Map<Long, PlanningPriceResponse> sortedPrices = new TreeMap<>(priceSnapshot);
        root.put("prices", sortedPrices);

        Map<Long, Object> recipeSnapshots = new TreeMap<>();
        for (MealPlanItem item : items) {
            Recipe r = item.getRecipe();
            recipeSnapshots.computeIfAbsent(r.getId(), id -> {
                List<Map<String, Object>> lineList = linesByRecipeId.getOrDefault(id, List.of()).stream()
                        .map(l -> Map.<String, Object>of(
                                "ingredientId", l.getIngredient().getId(),
                                "qtyG", l.getQtyG(),
                                "scalingType", l.getScalingType().name()))
                        .toList();
                Map<String, Object> recMap = new TreeMap<>();
                recMap.put("baseServings", r.getBaseServings());
                recMap.put("ingredients", lineList);
                recMap.put("slug", r.getSlug());
                recMap.put("updatedAt", r.getUpdatedAt() != null ? r.getUpdatedAt().toString() : null);
                return recMap;
            });
        }
        root.put("recipes", recipeSnapshots);

        try {
            return canonicalMapper.writeValueAsString(root);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize meal plan snapshot", ex);
        }
    }

    private SnapshotContext readSnapshotContext(String snapshotJson) {
        try {
            JsonNode root = canonicalMapper.readTree(snapshotJson);
            LocalDate asOfDate = LocalDate.parse(root.path("asOfDate").asText());
            Long locationId = root.hasNonNull("locationId") ? root.get("locationId").asLong() : null;
            BigDecimal householdServings = root.hasNonNull("householdServings")
                    ? root.get("householdServings").decimalValue()
                    : BigDecimal.ONE;
            Long seed = root.hasNonNull("seed") ? root.get("seed").asLong() : null;

            JsonNode cNode = root.path("constraints");
            List<String> likedCuisines = readStringArray(cNode.path("likedCuisines"));
            short maxSpice = (short) cNode.path("maxSpice").asInt(3);
            Integer maxCookMin = cNode.hasNonNull("maxCookMin") ? cNode.get("maxCookMin").asInt() : null;
            List<String> equipment = readStringArray(cNode.path("equipment"));
            short maxRepeats = (short) cNode.path("maxRepeatsPerWindow").asInt(2);
            RuleEngine.PlanningConstraints constraints = new RuleEngine.PlanningConstraints(
                    likedCuisines, maxSpice, maxCookMin, equipment, maxRepeats);

            Map<Long, BigDecimal> alreadyHave = new TreeMap<>();
            JsonNode haveNode = root.path("alreadyHaveGrams");
            if (haveNode.isObject()) {
                haveNode.properties().forEach(e -> alreadyHave.put(
                        Long.parseLong(e.getKey()), e.getValue().decimalValue()));
            }
            return new SnapshotContext(asOfDate, locationId, constraints, alreadyHave, householdServings, seed);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to parse meal plan snapshot", ex);
        }
    }

    private MealPlanResponse.InfeasibilityReport extractInfeasibilityFromSnapshot(MealPlan plan) {
        if (plan.getStatus() != MealPlanStatus.INFEASIBLE) {
            return null;
        }
        try {
            JsonNode infNode = canonicalMapper.readTree(plan.getSnapshotJson()).path("infeasibility");
            if (infNode.isMissingNode() || infNode.isNull()) {
                return null;
            }
            return canonicalMapper.treeToValue(infNode, MealPlanResponse.InfeasibilityReport.class);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private static List<String> readStringArray(JsonNode node) {
        List<String> list = new ArrayList<>();
        if (node.isArray()) {
            node.forEach(item -> list.add(item.asText()));
        }
        return list;
    }

    private OptimizationTelemetry extractTelemetry(MealPlan plan) {
        try {
            JsonNode optNode = canonicalMapper.readTree(plan.getSnapshotJson()).path("optimization");
            if (!optNode.isMissingNode() && !optNode.isNull()) {
                return canonicalMapper.treeToValue(optNode, OptimizationTelemetry.class);
            }
        } catch (JsonProcessingException ignored) {
        }
        return new OptimizationTelemetry(PlanningAlgorithm.GREEDY, "LEGACY", null, null, 0L, null);
    }

    private MealPlanResponse toResponse(
            MealPlan plan,
            List<MealPlanItem> items,
            List<RuleEngine.RoleBottleneck> bottlenecks,
            MealPlanResponse.InfeasibilityReport infeasibility,
            OptimizationTelemetry telemetry) {
        List<MealPlanResponse.MealPlanItemDto> itemDtos = items.stream()
                .map(i -> new MealPlanResponse.MealPlanItemDto(
                        i.getId(),
                        i.getPlanDate(),
                        i.getSlot(),
                        i.getRole(),
                        i.getRecipe().getId(),
                        i.getRecipe().getSlug(),
                        i.getRecipe().getName(),
                        i.getRecipe().getCuisine(),
                        i.getServings(),
                        i.isLeftover(),
                        i.getRecipe().getCookMin(),
                        i.getRecipe().getSpiceLevel(),
                        i.getRecipe().isAllergenDataComplete()))
                .toList();

        PlanCostRanges ranges = computePlanAndDailyCostRanges(plan, items);

        return new MealPlanResponse(
                plan.getId(),
                plan.getHousehold().getId(),
                plan.getStartDate(),
                plan.getEndDate(),
                plan.getStatus(),
                plan.getAlgorithmVersion(),
                telemetry.algorithmUsed(),
                telemetry.solverStatus(),
                telemetry.objective(),
                telemetry.gapPercent(),
                telemetry.runtimeMs(),
                telemetry.greedyCostPaise(),
                plan.getWindowBudgetPaise(),
                plan.getFreshBudgetPaise(),
                plan.getEstCostPaise(),
                plan.getFreshCostPaise(),
                plan.getStaplesCostPaise(),
                plan.getPurchaseCostPaise(),
                ranges.totalLowPaise(),
                ranges.totalHighPaise(),
                ranges.anyMissingPrice(),
                ranges.dailyCosts(),
                itemDtos,
                bottlenecks,
                infeasibility,
                plan.getCreatedAt());
    }

    private PlanCostRanges computePlanAndDailyCostRanges(MealPlan plan, List<MealPlanItem> items) {
        if (plan.getStatus() == MealPlanStatus.INFEASIBLE || items.isEmpty()) {
            return new PlanCostRanges(null, null, false, List.of());
        }
        Map<Long, PlanningPriceResponse> prices = extractSnapshotPrices(plan.getSnapshotJson());
        Map<Long, SnapshotRecipeData> recipeData = extractSnapshotRecipes(plan.getSnapshotJson());
        if (prices.isEmpty() || recipeData.isEmpty()) {
            return new PlanCostRanges(null, null, false, List.of());
        }

        Map<LocalDate, DailyAccumulator> byDate = new TreeMap<>();
        long planLow = 0L;
        long planHigh = 0L;
        boolean planAnyMissing = false;
        boolean planAnyLow = false;
        boolean planAnyHigh = false;

        for (MealPlanItem item : items) {
            SnapshotRecipeData rec = recipeData.get(item.getRecipe().getId());
            if (rec == null || rec.baseServings() == null || rec.baseServings().signum() <= 0) {
                continue;
            }
            DailyAccumulator dayAcc = byDate.computeIfAbsent(item.getPlanDate(), d -> new DailyAccumulator());
            for (SnapshotRecipeLine line : rec.lines()) {
                BigDecimal grams;
                if (item.isLeftover()) {
                    BigDecimal oneG = GroceryEngine.scaleQuantity(
                            line.qtyG(), rec.baseServings(), item.getServings(),
                            line.scalingType(), planningProperties.sublinearExponent());
                    BigDecimal twoG = GroceryEngine.scaleQuantity(
                            line.qtyG(), rec.baseServings(), item.getServings().multiply(BigDecimal.valueOf(2)),
                            line.scalingType(), planningProperties.sublinearExponent());
                    grams = twoG.subtract(oneG).max(BigDecimal.ZERO);
                } else {
                    grams = GroceryEngine.scaleQuantity(
                            line.qtyG(), rec.baseServings(), item.getServings(),
                            line.scalingType(), planningProperties.sublinearExponent());
                }
                PlanningPriceResponse p = prices.get(line.ingredientId());
                if (p == null) {
                    dayAcc.anyMissing = true;
                    planAnyMissing = true;
                    continue;
                }
                if (p.priceMissing()) {
                    dayAcc.anyMissing = true;
                    planAnyMissing = true;
                }
                int estPerKg = GroceryEngine.resolveConservativePaisePerKg(p);
                long estP = computeGramsPaise(grams, estPerKg);
                long lowP = p.rangeLowPaisePerKg() != null ? computeGramsPaise(grams, p.rangeLowPaisePerKg()) : estP;
                long highP = p.rangeHighPaisePerKg() != null ? computeGramsPaise(grams, p.rangeHighPaisePerKg()) : estP;

                dayAcc.estPaise += estP;
                dayAcc.lowPaise += lowP;
                dayAcc.highPaise += highP;
                planLow += lowP;
                planHigh += highP;
                planAnyLow = true;
                planAnyHigh = true;
            }
        }

        List<MealPlanResponse.DailyCostDto> dailyCosts = byDate.entrySet().stream()
                .map(e -> new MealPlanResponse.DailyCostDto(
                        e.getKey(),
                        e.getValue().estPaise,
                        e.getValue().lowPaise,
                        e.getValue().highPaise,
                        e.getValue().anyMissing))
                .toList();

        return new PlanCostRanges(
                planAnyLow ? planLow : null,
                planAnyHigh ? planHigh : null,
                planAnyMissing,
                dailyCosts);
    }

    private Map<Long, PlanningPriceResponse> extractSnapshotPrices(String snapshotJson) {
        Map<Long, PlanningPriceResponse> map = new LinkedHashMap<>();
        try {
            JsonNode pricesNode = canonicalMapper.readTree(snapshotJson).path("prices");
            if (pricesNode.isObject()) {
                for (Map.Entry<String, JsonNode> entry : pricesNode.properties()) {
                    long ingId = Long.parseLong(entry.getKey());
                    PlanningPriceResponse price = canonicalMapper.treeToValue(entry.getValue(), PlanningPriceResponse.class);
                    map.put(ingId, price);
                }
            }
        } catch (JsonProcessingException ignored) {
        }
        return map;
    }

    private Map<Long, SnapshotRecipeData> extractSnapshotRecipes(String snapshotJson) {
        Map<Long, SnapshotRecipeData> map = new LinkedHashMap<>();
        try {
            JsonNode recipesNode = canonicalMapper.readTree(snapshotJson).path("recipes");
            if (recipesNode.isObject()) {
                for (Map.Entry<String, JsonNode> entry : recipesNode.properties()) {
                    long recipeId = Long.parseLong(entry.getKey());
                    JsonNode rNode = entry.getValue();
                    BigDecimal baseServings = rNode.path("baseServings").decimalValue();
                    List<SnapshotRecipeLine> lines = new ArrayList<>();
                    JsonNode ingArr = rNode.path("ingredients");
                    if (ingArr.isArray()) {
                        for (JsonNode lNode : ingArr) {
                            long ingId = lNode.path("ingredientId").asLong();
                            BigDecimal qtyG = lNode.path("qtyG").decimalValue();
                            ScalingType st = ScalingType.valueOf(lNode.path("scalingType").asText("LINEAR"));
                            lines.add(new SnapshotRecipeLine(ingId, qtyG, st));
                        }
                    }
                    map.put(recipeId, new SnapshotRecipeData(baseServings, lines));
                }
            }
        } catch (JsonProcessingException ignored) {
        }
        return map;
    }

    private static RangeTotals computeGroceryRangeTotals(
            List<GroceryItem> items, Map<Long, PlanningPriceResponse> prices) {
        long consLow = 0L;
        long consHigh = 0L;
        long purchLow = 0L;
        long purchHigh = 0L;
        boolean anyMissing = false;
        boolean anyRange = false;

        for (GroceryItem item : items) {
            PlanningPriceResponse p = prices.get(item.getIngredient().getId());
            if (p == null) {
                consLow += item.getConsumptionCostPaise();
                consHigh += item.getConsumptionCostPaise();
                purchLow += item.getCostPaise();
                purchHigh += item.getCostPaise();
                continue;
            }
            anyRange = true;
            if (p.priceMissing()) {
                anyMissing = true;
            }
            BigDecimal netG = item.getQtyNeededG().subtract(item.getAlreadyHaveG()).max(BigDecimal.ZERO);
            BigDecimal buyG = BigDecimal.valueOf(item.getQtyToBuyG());
            int cLow = p.rangeLowPaisePerKg() != null
                    ? (int) computeGramsPaise(netG, p.rangeLowPaisePerKg()) : item.getConsumptionCostPaise();
            int cHigh = p.rangeHighPaisePerKg() != null
                    ? (int) computeGramsPaise(netG, p.rangeHighPaisePerKg()) : item.getConsumptionCostPaise();
            int pLow = p.rangeLowPaisePerKg() != null
                    ? (int) computeGramsPaise(buyG, p.rangeLowPaisePerKg()) : item.getCostPaise();
            int pHigh = p.rangeHighPaisePerKg() != null
                    ? (int) computeGramsPaise(buyG, p.rangeHighPaisePerKg()) : item.getCostPaise();
            consLow += cLow;
            consHigh += cHigh;
            purchLow += pLow;
            purchHigh += pHigh;
        }
        return new RangeTotals(
                anyRange ? consLow : null,
                anyRange ? consHigh : null,
                anyRange ? purchLow : null,
                anyRange ? purchHigh : null,
                anyMissing);
    }

    private static GroceryListResponse.GroceryItemDto toGroceryDto(
            GroceryItem item, PlanningPriceResponse price) {
        BigDecimal netG = item.getQtyNeededG().subtract(item.getAlreadyHaveG()).max(BigDecimal.ZERO);
        BigDecimal buyG = BigDecimal.valueOf(item.getQtyToBuyG());

        Integer purchLow = price != null && price.rangeLowPaisePerKg() != null
                ? (int) computeGramsPaise(buyG, price.rangeLowPaisePerKg()) : null;
        Integer purchHigh = price != null && price.rangeHighPaisePerKg() != null
                ? (int) computeGramsPaise(buyG, price.rangeHighPaisePerKg()) : null;
        Integer consLow = price != null && price.rangeLowPaisePerKg() != null
                ? (int) computeGramsPaise(netG, price.rangeLowPaisePerKg()) : null;
        Integer consHigh = price != null && price.rangeHighPaisePerKg() != null
                ? (int) computeGramsPaise(netG, price.rangeHighPaisePerKg()) : null;
        PlanningPriceSource src = price != null ? price.sourceType() : null;
        boolean missing = price != null && price.priceMissing();

        return new GroceryListResponse.GroceryItemDto(
                item.getIngredient().getId(),
                item.getIngredient().getName(),
                item.getQtyNeededG(),
                item.getAlreadyHaveG(),
                item.getQtyToBuyG(),
                item.getPackages(),
                item.getPackageSizeG(),
                item.getCostPaise(),
                item.getConsumptionCostPaise(),
                purchLow,
                purchHigh,
                consLow,
                consHigh,
                src,
                missing,
                item.getConfidence(),
                item.isStaple(),
                item.isLooseAssumed(),
                item.isExcessPerishableWarning());
    }

    private static long computeGramsPaise(BigDecimal grams, int paisePerKg) {
        if (paisePerKg <= 0 || grams == null || grams.compareTo(BigDecimal.ZERO) <= 0) {
            return 0L;
        }
        return grams.multiply(BigDecimal.valueOf(paisePerKg))
                .divide(BigDecimal.valueOf(1_000), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    private static final class DailyAccumulator {
        long estPaise;
        long lowPaise;
        long highPaise;
        boolean anyMissing;
    }

    private record PlanCostRanges(
            Long totalLowPaise,
            Long totalHighPaise,
            boolean anyMissingPrice,
            List<MealPlanResponse.DailyCostDto> dailyCosts) {
    }

    private record SnapshotRecipeLine(long ingredientId, BigDecimal qtyG, ScalingType scalingType) {
    }

    private record SnapshotRecipeData(BigDecimal baseServings, List<SnapshotRecipeLine> lines) {
    }

    private record RangeTotals(
            Long consLow,
            Long consHigh,
            Long purchLow,
            Long purchHigh,
            boolean anyMissingPrice) {
    }

    private record OptimizationTelemetry(
            PlanningAlgorithm algorithmUsed,
            String solverStatus,
            Double objective,
            Double gapPercent,
            long runtimeMs,
            Long greedyCostPaise) {
    }

    private record SnapshotContext(
            LocalDate asOfDate,
            Long locationId,
            RuleEngine.PlanningConstraints constraints,
            Map<Long, BigDecimal> alreadyHaveGrams,
            BigDecimal householdServings,
            Long seed) {
    }
}
