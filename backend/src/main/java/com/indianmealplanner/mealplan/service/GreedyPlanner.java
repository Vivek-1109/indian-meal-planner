package com.indianmealplanner.mealplan.service;

import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.dietary.model.MealTemplate;
import com.indianmealplanner.dietary.repository.MealTemplateRepository;
import com.indianmealplanner.dietary.service.PlanVerifier;
import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.grocery.service.GroceryEngine;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.mealplan.model.MealPlanItem;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.service.PriceService;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deterministic greedy meal planner with rule-engine filtering, scoring, leftover support, and budget repair.
 */
@Service
@Transactional(readOnly = true)
public class GreedyPlanner {

    private final RuleEngine ruleEngine;
    private final RecipeScorer recipeScorer;
    private final ServingsCalculator servingsCalculator;
    private final MealTemplateRepository templateRepository;
    private final HouseholdMemberRepository memberRepository;
    private final GroceryEngine groceryEngine;
    private final PriceService priceService;
    private final PlanVerifier planVerifier;
    private final PlanningProperties planningProperties;

    public GreedyPlanner(
            RuleEngine ruleEngine,
            RecipeScorer recipeScorer,
            ServingsCalculator servingsCalculator,
            MealTemplateRepository templateRepository,
            HouseholdMemberRepository memberRepository,
            GroceryEngine groceryEngine,
            PriceService priceService,
            PlanVerifier planVerifier,
            PlanningProperties planningProperties) {
        this.ruleEngine = ruleEngine;
        this.recipeScorer = recipeScorer;
        this.servingsCalculator = servingsCalculator;
        this.templateRepository = templateRepository;
        this.memberRepository = memberRepository;
        this.groceryEngine = groceryEngine;
        this.priceService = priceService;
        this.planVerifier = planVerifier;
        this.planningProperties = planningProperties;
    }

    public GreedyPlanResult generate(
            Household household,
            LocalDate startDate,
            LocalDate endDate,
            List<MealType> requestedSlots,
            RuleEngine.PlanningConstraints overrides,
            Map<Long, BigDecimal> alreadyHaveGrams,
            Long locationId,
            LocalDate asOfDate,
            BudgetLedgerService.WindowBudgetAllowance budgetAllowance,
            Long seed) {
        RuleEngine.FilterResult filtered = ruleEngine.evaluateForVerifiedHousehold(household, overrides);
        List<HouseholdMember> members = memberRepository.findAllByHouseholdIdOrderByIdAsc(household.getId());
        BigDecimal householdServings = servingsCalculator.computeHouseholdServings(members);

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

        if (templatesBySlot.isEmpty()) {
            return GreedyPlanResult.infeasible(
                    0L,
                    orderedSlots.stream().map(s -> s.name() + " (no meal templates configured)").toList(),
                    filtered.bottlenecks(),
                    List.of("Import meal_templates.csv before generating plans"),
                    filtered,
                    Map.of(),
                    Map.of(),
                    householdServings,
                    seed);
        }

        Map<Long, Integer> scores = recipeScorer.scoreAll(
                filtered.eligibleRecipes(),
                filtered.linesByRecipeId(),
                filtered.effectiveConstraints(),
                filtered.nonStrictDislikedIngredientIds());

        Map<Long, PlanningPriceResponse> priceCache = new LinkedHashMap<>();
        Map<Long, Long> marginalCostByRecipe = new HashMap<>();
        Map<Long, Set<Long>> ingredientIdsByRecipe = new HashMap<>();

        for (Recipe recipe : filtered.eligibleRecipes()) {
            List<RecipeIngredient> lines = filtered.linesByRecipeId().getOrDefault(recipe.getId(), List.of());
            marginalCostByRecipe.put(
                    recipe.getId(),
                    computeMarginalCostPaise(recipe, lines, householdServings, locationId, asOfDate, priceCache));
            ingredientIdsByRecipe.put(
                    recipe.getId(),
                    lines.stream().map(l -> l.getIngredient().getId()).collect(Collectors.toSet()));
        }

        List<PlannedSlotEntry> entries = new ArrayList<>();
        List<String> unfillableSlots = new ArrayList<>();
        Map<Long, Integer> cookCounts = new HashMap<>();
        Set<Long> usedIngredientIds = new HashSet<>();
        Map<SlotDateKey, Long> lastSlotRecipe = new HashMap<>();
        Map<DaySlotRoleKey, Recipe> lunchSelectionByDayRole = new HashMap<>();

        String previousCuisine = null;
        int maxRepeats = filtered.effectiveConstraints().maxRepeatsPerWindow();

        for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
            for (MealType slot : orderedSlots) {
                List<MealTemplate> templates = templatesBySlot.getOrDefault(slot, List.of());
                for (MealTemplate template : templates) {
                    RecipeRole role = template.getRole();

                    // Batch-friendly leftover reuse: lunch DAL_OR_PROTEIN or SABZI can carry over to dinner
                    if (slot == MealType.DINNER
                            && (role == RecipeRole.DAL_OR_PROTEIN || role == RecipeRole.SABZI)) {
                        Recipe lunchPick = lunchSelectionByDayRole.get(new DaySlotRoleKey(date, role));
                        if (lunchPick != null
                                && lunchPick.isBatchFriendly()
                                && lunchPick.isLeftoverOk()
                                && lunchPick.getMealTypes().contains(MealType.DINNER)) {
                            entries.add(new PlannedSlotEntry(
                                    date, slot, role, lunchPick, householdServings, true, template.isRequired()));
                            lastSlotRecipe.put(new SlotDateKey(date, slot, role), lunchPick.getId());
                            continue;
                        }
                    }

                    LocalDate yesterday = date.minusDays(1);
                    Long yesterdayRecipeId = lastSlotRecipe.get(new SlotDateKey(yesterday, slot, role));
                    String prevSlotCuisine = previousCuisine;

                    List<Recipe> candidates = filtered.eligibleRecipes().stream()
                            .filter(r -> r.getRole() == role)
                            .filter(r -> r.getMealTypes().contains(slot))
                            .filter(r -> cookCounts.getOrDefault(r.getId(), 0) < maxRepeats)
                            .filter(r -> !(role.isMainRole() && r.getId().equals(yesterdayRecipeId)))
                            .sorted(candidateComparator(
                                    scores, prevSlotCuisine, usedIngredientIds, ingredientIdsByRecipe, marginalCostByRecipe))
                            .toList();

                    if (candidates.isEmpty()) {
                        if (template.isRequired()) {
                            unfillableSlots.add(date + " " + slot + "/" + role);
                        }
                        continue;
                    }

                    Recipe chosen = candidates.get(0);
                    entries.add(new PlannedSlotEntry(
                            date, slot, role, chosen, householdServings, false, template.isRequired()));
                    cookCounts.merge(chosen.getId(), 1, Integer::sum);
                    usedIngredientIds.addAll(ingredientIdsByRecipe.getOrDefault(chosen.getId(), Set.of()));
                    lastSlotRecipe.put(new SlotDateKey(date, slot, role), chosen.getId());
                    previousCuisine = chosen.getCuisine();

                    if (slot == MealType.LUNCH) {
                        lunchSelectionByDayRole.put(new DaySlotRoleKey(date, role), chosen);
                    }
                }
            }
        }

        if (!unfillableSlots.isEmpty()) {
            List<String> suggestions = buildUnfillableSuggestions(filtered, maxRepeats);
            return GreedyPlanResult.infeasible(
                    0L,
                    unfillableSlots,
                    filtered.bottlenecks(),
                    suggestions,
                    filtered,
                    scores,
                    priceCache,
                    householdServings,
                    seed);
        }

        GroceryEngine.GroceryPlanResult grocery = recomputeGrocery(
                entries, filtered.linesByRecipeId(), alreadyHaveGrams, locationId, asOfDate, priceCache);

        // Budget repair passes
        int maxRepairs = planningProperties.maxRepairPasses();
        for (int pass = 0; pass < maxRepairs && isOverBudget(grocery, budgetAllowance); pass++) {
            RuleEngine.FilterResult refreshedRules = ruleEngine.evaluateForVerifiedHousehold(household, overrides);
            boolean improved = runSingleRepairPass(
                    entries,
                    refreshedRules,
                    cookCounts,
                    maxRepeats,
                    marginalCostByRecipe,
                    ingredientIdsByRecipe);
            if (!improved) {
                break;
            }
            grocery = recomputeGrocery(
                    entries, refreshedRules.linesByRecipeId(), alreadyHaveGrams, locationId, asOfDate, priceCache);
        }

        if (isOverBudget(grocery, budgetAllowance)) {
            long freshShortfall = Math.max(
                    0L, grocery.freshConsumptionCostPaise() - budgetAllowance.freshBudgetPaise());
            long totalShortfall = Math.max(
                    0L, grocery.totalConsumptionCostPaise() - budgetAllowance.totalBudgetPaise());
            long shortfall = Math.max(freshShortfall, totalShortfall);
            List<String> suggestions = buildBudgetSuggestions(shortfall, entries, maxRepeats);
            return GreedyPlanResult.infeasible(
                    shortfall,
                    List.of(),
                    filtered.bottlenecks(),
                    suggestions,
                    filtered,
                    scores,
                    priceCache,
                    householdServings,
                    seed);
        }

        // Independent safety verification prior to returning feasible plan
        List<MealPlanItem> itemsForVerification = entries.stream()
                .map(e -> new MealPlanItem(null, e.date(), e.slot(), e.role(), e.recipe(), e.servings(), e.leftover()))
                .toList();
        planVerifier.verifyOrThrow(household.getId(), itemsForVerification, overrides);

        return GreedyPlanResult.feasible(
                entries,
                grocery,
                filtered,
                scores,
                priceCache,
                householdServings,
                seed);
    }

    private boolean runSingleRepairPass(
            List<PlannedSlotEntry> entries,
            RuleEngine.FilterResult refreshedRules,
            Map<Long, Integer> cookCounts,
            int maxRepeats,
            Map<Long, Long> marginalCostByRecipe,
            Map<Long, Set<Long>> ingredientIdsByRecipe) {
        // Order non-leftover entries from highest marginal cost to lowest
        List<Integer> candidateIndices = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            if (!entries.get(i).leftover()) {
                candidateIndices.add(i);
            }
        }
        candidateIndices.sort(Comparator
                .comparingLong((Integer idx) -> marginalCostByRecipe.getOrDefault(entries.get(idx).recipe().getId(), 0L))
                .reversed()
                .thenComparingInt(i -> i));

        Set<Long> activeIngredients = entries.stream()
                .flatMap(e -> ingredientIdsByRecipe.getOrDefault(e.recipe().getId(), Set.of()).stream())
                .collect(Collectors.toSet());

        for (int idx : candidateIndices) {
            PlannedSlotEntry current = entries.get(idx);
            long currentCost = marginalCostByRecipe.getOrDefault(current.recipe().getId(), 0L);

            LocalDate yesterday = current.date().minusDays(1);
            LocalDate tomorrow = current.date().plusDays(1);
            Set<Long> adjacentRecipeIds = entries.stream()
                    .filter(e -> e.slot() == current.slot() && e.role() == current.role())
                    .filter(e -> e.date().equals(yesterday) || e.date().equals(tomorrow))
                    .map(e -> e.recipe().getId())
                    .collect(Collectors.toSet());

            List<Recipe> cheaper = refreshedRules.eligibleRecipes().stream()
                    .filter(r -> r.getRole() == current.role())
                    .filter(r -> r.getMealTypes().contains(current.slot()))
                    .filter(r -> !r.getId().equals(current.recipe().getId()))
                    .filter(r -> marginalCostByRecipe.getOrDefault(r.getId(), Long.MAX_VALUE) < currentCost)
                    .filter(r -> cookCounts.getOrDefault(r.getId(), 0) < maxRepeats)
                    .filter(r -> !(current.role().isMainRole() && adjacentRecipeIds.contains(r.getId())))
                    .sorted(Comparator
                            .comparingLong((Recipe r) -> marginalCostByRecipe.getOrDefault(r.getId(), Long.MAX_VALUE))
                            .thenComparing(Comparator.comparingInt((Recipe r) -> overlapCount(
                                    ingredientIdsByRecipe.getOrDefault(r.getId(), Set.of()), activeIngredients))
                                    .reversed())
                            .thenComparingLong(Recipe::getId))
                    .toList();

            if (!cheaper.isEmpty()) {
                Recipe replacement = cheaper.get(0);
                cookCounts.computeIfPresent(current.recipe().getId(), (k, v) -> v > 1 ? v - 1 : null);
                cookCounts.merge(replacement.getId(), 1, Integer::sum);
                entries.set(idx, new PlannedSlotEntry(
                        current.date(),
                        current.slot(),
                        current.role(),
                        replacement,
                        current.servings(),
                        false,
                        current.required()));
                return true;
            }
        }

        // If no cheaper swap exists, drop the most expensive optional entry
        int mostExpensiveOptionalIdx = -1;
        long maxOptCost = -1L;
        for (int i = 0; i < entries.size(); i++) {
            PlannedSlotEntry e = entries.get(i);
            if (!e.required()) {
                long cost = marginalCostByRecipe.getOrDefault(e.recipe().getId(), 0L);
                if (cost > maxOptCost) {
                    maxOptCost = cost;
                    mostExpensiveOptionalIdx = i;
                }
            }
        }
        if (mostExpensiveOptionalIdx >= 0) {
            PlannedSlotEntry removed = entries.remove(mostExpensiveOptionalIdx);
            if (!removed.leftover()) {
                cookCounts.computeIfPresent(removed.recipe().getId(), (k, v) -> v > 1 ? v - 1 : null);
            }
            return true;
        }
        return false;
    }

    private GroceryEngine.GroceryPlanResult recomputeGrocery(
            List<PlannedSlotEntry> entries,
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

    private long computeMarginalCostPaise(
            Recipe recipe,
            List<RecipeIngredient> lines,
            BigDecimal targetServings,
            Long locationId,
            LocalDate asOfDate,
            Map<Long, PlanningPriceResponse> priceCache) {
        long sum = 0L;
        for (RecipeIngredient line : lines) {
            if (line.isOptional()) {
                continue;
            }
            BigDecimal scaledG = GroceryEngine.scaleQuantity(
                    line.getQtyG(),
                    recipe.getBaseServings(),
                    targetServings,
                    line.getScalingType(),
                    planningProperties.sublinearExponent());
            PlanningPriceResponse price = priceCache.computeIfAbsent(
                    line.getIngredient().getId(),
                    id -> priceService.getPlanningPrice(id, locationId, asOfDate));
            int paisePerKg = !price.priceMissing() && price.pricePerKgPaise() != null
                    ? price.pricePerKgPaise()
                    : (price.rangeHighPaisePerKg() != null ? price.rangeHighPaisePerKg() : 0);
            sum += scaledG.multiply(BigDecimal.valueOf(paisePerKg))
                    .divide(BigDecimal.valueOf(1_000), 0, RoundingMode.HALF_UP)
                    .longValueExact();
        }
        return sum;
    }

    private static Comparator<Recipe> candidateComparator(
            Map<Long, Integer> scores,
            String prevCuisine,
            Set<Long> usedIngredientIds,
            Map<Long, Set<Long>> ingredientIdsByRecipe,
            Map<Long, Long> marginalCostByRecipe) {
        return Comparator
                .comparingInt((Recipe r) -> scores.getOrDefault(r.getId(), 0))
                .reversed()
                .thenComparingInt(r -> (prevCuisine != null && prevCuisine.equalsIgnoreCase(r.getCuisine())) ? 1 : 0)
                .thenComparing(Comparator.comparingInt((Recipe r) -> overlapCount(
                        ingredientIdsByRecipe.getOrDefault(r.getId(), Set.of()), usedIngredientIds)).reversed())
                .thenComparingLong(r -> marginalCostByRecipe.getOrDefault(r.getId(), Long.MAX_VALUE))
                .thenComparingLong(Recipe::getId);
    }

    private static int overlapCount(Set<Long> a, Set<Long> b) {
        int count = 0;
        for (Long id : a) {
            if (b.contains(id)) {
                count++;
            }
        }
        return count;
    }

    private static boolean isOverBudget(
            GroceryEngine.GroceryPlanResult grocery,
            BudgetLedgerService.WindowBudgetAllowance allowance) {
        return grocery.freshConsumptionCostPaise() > allowance.freshBudgetPaise()
                || grocery.totalConsumptionCostPaise() > allowance.totalBudgetPaise();
    }

    private static List<String> buildUnfillableSuggestions(RuleEngine.FilterResult filtered, int maxRepeats) {
        List<String> suggestions = new ArrayList<>();
        suggestions.add("Increase maxRepeatsPerWindow (currently " + maxRepeats + ") or shorten the planning window");
        if (filtered.effectiveConstraints().maxCookMin() != null) {
            suggestions.add("Relax maxCookMin (" + filtered.effectiveConstraints().maxCookMin() + " min)");
        }
        if (filtered.effectiveConstraints().maxSpice() < 5) {
            suggestions.add("Relax maxSpice (currently " + filtered.effectiveConstraints().maxSpice() + ")");
        }
        if (!filtered.effectiveConstraints().equipment().isEmpty()) {
            suggestions.add("Check household equipment list so compatible recipes are not excluded");
        }
        if (!filtered.bottlenecks().isEmpty()) {
            suggestions.add("Strict member rules bottlenecked role(s); per-member variants are planned for v2");
        }
        return suggestions;
    }

    private static List<String> buildBudgetSuggestions(
            long shortfallPaise,
            List<PlannedSlotEntry> entries,
            int maxRepeats) {
        List<String> suggestions = new ArrayList<>();
        long rupees = (shortfallPaise + 99L) / 100L;
        suggestions.add("Increase window/monthly budget by at least Rs " + rupees
                + " (shortfall: " + shortfallPaise + " paise)");
        suggestions.add("Increase maxRepeatsPerWindow (currently " + maxRepeats + ") to allow cheaper repeats");
        suggestions.add("Provide alreadyHave pantry items at generation time to reduce new purchases");
        long distinctSlots = entries.stream().map(PlannedSlotEntry::slot).distinct().count();
        if (distinctSlots > 1) {
            suggestions.add("Plan fewer meal slots in this window (currently " + distinctSlots + ")");
        }
        return suggestions;
    }

    private record SlotDateKey(LocalDate date, MealType slot, RecipeRole role) {
    }

    private record DaySlotRoleKey(LocalDate date, RecipeRole role) {
    }

    public record PlannedSlotEntry(
            LocalDate date,
            MealType slot,
            RecipeRole role,
            Recipe recipe,
            BigDecimal servings,
            boolean leftover,
            boolean required) {
    }

    public record GreedyPlanResult(
            boolean feasible,
            long shortfallPaise,
            List<String> unfillableSlots,
            List<RuleEngine.RoleBottleneck> bottlenecks,
            List<String> suggestedFixes,
            List<PlannedSlotEntry> entries,
            GroceryEngine.GroceryPlanResult grocery,
            RuleEngine.FilterResult filterResult,
            Map<Long, Integer> recipeScores,
            Map<Long, PlanningPriceResponse> priceSnapshot,
            BigDecimal householdServings,
            Long seed) {

        static GreedyPlanResult feasible(
                List<PlannedSlotEntry> entries,
                GroceryEngine.GroceryPlanResult grocery,
                RuleEngine.FilterResult filterResult,
                Map<Long, Integer> scores,
                Map<Long, PlanningPriceResponse> priceSnapshot,
                BigDecimal householdServings,
                Long seed) {
            return new GreedyPlanResult(
                    true, 0L, List.of(), filterResult.bottlenecks(), List.of(),
                    entries, grocery, filterResult, scores, priceSnapshot, householdServings, seed);
        }

        static GreedyPlanResult infeasible(
                long shortfallPaise,
                List<String> unfillableSlots,
                List<RuleEngine.RoleBottleneck> bottlenecks,
                List<String> suggestedFixes,
                RuleEngine.FilterResult filterResult,
                Map<Long, Integer> scores,
                Map<Long, PlanningPriceResponse> priceSnapshot,
                BigDecimal householdServings,
                Long seed) {
            return new GreedyPlanResult(
                    false, shortfallPaise, unfillableSlots, bottlenecks, suggestedFixes,
                    List.of(), null, filterResult, scores, priceSnapshot, householdServings, seed);
        }
    }
}

