package com.indianmealplanner.optimization.service;

import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;
import com.google.ortools.sat.Literal;
import com.indianmealplanner.mealplan.service.GreedyPlanner;
import com.indianmealplanner.optimization.config.OptimizationProperties;
import com.indianmealplanner.optimization.service.OptimizationInput.CandidateRecipe;
import com.indianmealplanner.optimization.service.OptimizationInput.DayRoleKey;
import com.indianmealplanner.optimization.service.OptimizationInput.IngredientSpec;
import com.indianmealplanner.optimization.service.OptimizationInput.PackageOption;
import com.indianmealplanner.optimization.service.OptimizationInput.SlotDayRole;
import com.indianmealplanner.optimization.service.OptimizationInput.SlotKey;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/**
 * Pure OR-Tools CP-SAT model builder operating solely on pre-filtered safe recipes and precomputed integer coefficients.
 */
@Component
public class PlanModelBuilder {

    public static final long BUDGET_SLACK_PENALTY_PER_PAISE = 10_000_000L;

    public BuiltModel buildModel(
            OptimizationInput input,
            OptimizationProperties props,
            ModelBuildOptions options) {
        OrToolsLoader.ensureLoaded();

        List<SlotDayRole> orderedSlots = input.slots().stream()
                .sorted(Comparator
                        .comparingInt(SlotDayRole::dayIndex)
                        .thenComparingInt(s -> s.slot().ordinal())
                        .thenComparingInt(s -> s.role().ordinal()))
                .toList();

        // Group candidates by role & check required slots have at least one eligible candidate
        Map<SlotKey, List<CandidateRecipe>> candidatesBySlot = new LinkedHashMap<>();
        List<String> unfillableSlots = new ArrayList<>();
        Set<Long> activeCandidateIds = new HashSet<>();

        for (SlotDayRole slot : orderedSlots) {
            SlotKey key = new SlotKey(slot.dayIndex(), slot.slot(), slot.role());
            List<CandidateRecipe> eligible = input.candidates().stream()
                    .filter(c -> c.role() == slot.role() && c.mealTypes().contains(slot.slot()))
                    .sorted(Comparator.comparingLong(CandidateRecipe::recipeId))
                    .toList();
            candidatesBySlot.put(key, eligible);
            if (eligible.isEmpty() && slot.required()) {
                unfillableSlots.add(slot.date() + " " + slot.slot() + "/" + slot.role());
            } else {
                eligible.forEach(c -> activeCandidateIds.add(c.recipeId()));
            }
        }

        if (!unfillableSlots.isEmpty()) {
            return BuiltModel.unfillable(unfillableSlots, activeCandidateIds.size());
        }

        CpModel model = new CpModel();
        int varCount = 0;

        // 1. x[slot, r] boolean variables
        List<SlotVars> slotVarsList = new ArrayList<>(orderedSlots.size());
        Map<SlotKey, SlotVars> slotVarsMap = new LinkedHashMap<>();
        Map<Long, List<BoolVar>> varsByRecipeId = new HashMap<>();
        Map<Long, CandidateRecipe> candidateById = new LinkedHashMap<>();
        Map<String, List<BoolVar>> varsByCuisine = new TreeMap<>();

        for (SlotDayRole slot : orderedSlots) {
            SlotKey key = new SlotKey(slot.dayIndex(), slot.slot(), slot.role());
            List<CandidateRecipe> cands = candidatesBySlot.getOrDefault(key, List.of());
            Map<Long, CandidateSlotVar> byRecipe = new LinkedHashMap<>();
            List<Literal> slotLiterals = new ArrayList<>(cands.size());
            Long greedyPick = input.greedyHintRecipeIds() != null ? input.greedyHintRecipeIds().get(key) : null;

            for (CandidateRecipe cand : cands) {
                candidateById.putIfAbsent(cand.recipeId(), cand);
                String name = "x_d%d_%s_%s_r%d".formatted(
                        slot.dayIndex(), slot.slot().name(), slot.role().name(), cand.recipeId());
                BoolVar bv = model.newBoolVar(name);
                varCount++;

                CandidateSlotVar slotVar = new CandidateSlotVar(cand, bv);
                byRecipe.put(cand.recipeId(), slotVar);
                slotLiterals.add(bv);
                varsByRecipeId.computeIfAbsent(cand.recipeId(), k -> new ArrayList<>()).add(bv);

                String normCuisine = normalizeCuisine(cand.cuisine());
                if (normCuisine != null) {
                    varsByCuisine.computeIfAbsent(normCuisine, k -> new ArrayList<>()).add(bv);
                }

                if (greedyPick != null) {
                    model.addHint(bv, cand.recipeId().equals(greedyPick) ? 1L : 0L);
                }
            }

            if (!slotLiterals.isEmpty()) {
                Literal[] arr = slotLiterals.toArray(Literal[]::new);
                if (slot.required()) {
                    model.addExactlyOne(arr);
                } else {
                    model.addAtMostOne(arr);
                }
            }

            SlotVars sv = new SlotVars(slot, key, byRecipe);
            slotVarsList.add(sv);
            slotVarsMap.put(key, sv);
        }

        // 2. Daily batch leftover booleans: LUNCH -> DINNER carryover for DAL_OR_PROTEIN and SABZI
        Map<LeftoverKey, BoolVar> leftoverVars = new LinkedHashMap<>();
        Map<Long, List<BoolVar>> leftoverVarsByRecipeId = new HashMap<>();
        Map<Integer, List<LeftoverTerm>> leftoverCookSavingsByDay = new HashMap<>();
        Map<Long, List<LeftoverIngTerm>> leftoverIngSavingsByIngId = new HashMap<>();

        for (int d = 0; d < input.windowDays(); d++) {
            for (RecipeRole role : List.of(RecipeRole.DAL_OR_PROTEIN, RecipeRole.SABZI)) {
                SlotVars lunchSlot = slotVarsMap.get(new SlotKey(d, MealType.LUNCH, role));
                SlotVars dinnerSlot = slotVarsMap.get(new SlotKey(d, MealType.DINNER, role));
                if (lunchSlot == null || dinnerSlot == null) {
                    continue;
                }
                for (CandidateSlotVar lunchCandVar : lunchSlot.byRecipeId().values()) {
                    CandidateRecipe cand = lunchCandVar.candidate();
                    if (!cand.batchFriendly() || !cand.leftoverOk()) {
                        continue;
                    }
                    CandidateSlotVar dinnerCandVar = dinnerSlot.byRecipeId().get(cand.recipeId());
                    if (dinnerCandVar == null) {
                        continue;
                    }
                    BoolVar lv = model.newBoolVar("lv_d%d_%s_r%d".formatted(d, role.name(), cand.recipeId()));
                    varCount++;

                    // Exact linear equivalence: lv == (lunch == cand AND dinner == cand)
                    model.addLessOrEqual(lv, lunchCandVar.var());
                    model.addLessOrEqual(lv, dinnerCandVar.var());
                    model.addGreaterOrEqual(
                            LinearExpr.weightedSum(
                                    new IntVar[]{lv, lunchCandVar.var(), dinnerCandVar.var()},
                                    new long[]{1L, -1L, -1L}),
                            -1L);

                    LeftoverKey lk = new LeftoverKey(d, role, cand.recipeId());
                    leftoverVars.put(lk, lv);
                    leftoverVarsByRecipeId.computeIfAbsent(cand.recipeId(), k -> new ArrayList<>()).add(lv);
                    leftoverCookSavingsByDay.computeIfAbsent(d, k -> new ArrayList<>())
                            .add(new LeftoverTerm(lv, cand.cookMin()));

                    for (Map.Entry<Long, Integer> e : cand.leftoverSavingGrams().entrySet()) {
                        if (e.getValue() > 0) {
                            leftoverIngSavingsByIngId.computeIfAbsent(e.getKey(), k -> new ArrayList<>())
                                    .add(new LeftoverIngTerm(lv, e.getValue()));
                        }
                    }

                    if (input.greedyLeftoverKeys() != null
                            && input.greedyHintRecipeIds() != null) {
                        Long dinnerPick = input.greedyHintRecipeIds().get(new SlotKey(d, MealType.DINNER, role));
                        boolean isLvHint = input.greedyLeftoverKeys().contains(new DayRoleKey(d, role))
                                && cand.recipeId().equals(dinnerPick);
                        model.addHint(lv, isLvHint ? 1L : 0L);
                    }
                }
            }
        }

        // 3. Repeat limits & consecutive-day no-repeat on main roles
        if (options.enforceRepeatsAndConsecutive()) {
            for (Map.Entry<Long, List<BoolVar>> entry : varsByRecipeId.entrySet()) {
                LinearExprBuilder cookExpr = LinearExpr.newBuilder();
                for (BoolVar xv : entry.getValue()) {
                    cookExpr.add(xv);
                }
                for (BoolVar lvv : leftoverVarsByRecipeId.getOrDefault(entry.getKey(), List.of())) {
                    cookExpr.addTerm(lvv, -1L);
                }
                model.addLessOrEqual(cookExpr.build(), input.maxRepeatsPerWindow());
            }

            // No identical main-role recipe on consecutive days in the same slot/role
            for (int d = 0; d < input.windowDays() - 1; d++) {
                for (MealType mt : MealType.values()) {
                    for (RecipeRole role : RecipeRole.values()) {
                        if (!role.isMainRole()) {
                            continue;
                        }
                        SlotVars today = slotVarsMap.get(new SlotKey(d, mt, role));
                        SlotVars tomorrow = slotVarsMap.get(new SlotKey(d + 1, mt, role));
                        if (today == null || tomorrow == null) {
                            continue;
                        }
                        for (Map.Entry<Long, CandidateSlotVar> e : today.byRecipeId().entrySet()) {
                            CandidateSlotVar next = tomorrow.byRecipeId().get(e.getKey());
                            if (next != null) {
                                model.addLessOrEqual(
                                        LinearExpr.sum(new IntVar[]{e.getValue().var(), next.var()}),
                                        1L);
                            }
                        }
                    }
                }
            }
        }

        // 4. Variety variables: distinct recipes and distinct cuisines
        Map<RecipeRole, List<BoolVar>> usedRecipesByRole = new EnumMap<>(RecipeRole.class);
        List<BoolVar> allUsedRecipeVars = new ArrayList<>();
        for (Map.Entry<Long, List<BoolVar>> entry : varsByRecipeId.entrySet()) {
            Long recipeId = entry.getKey();
            CandidateRecipe cand = candidateById.get(recipeId);
            List<BoolVar> occ = entry.getValue();
            BoolVar usedR = model.newBoolVar("used_r%d".formatted(recipeId));
            varCount++;

            LinearExprBuilder sumExpr = LinearExpr.newBuilder();
            for (BoolVar xv : occ) {
                model.addLessOrEqual(xv, usedR);
                sumExpr.add(xv);
            }
            model.addLessOrEqual(usedR, sumExpr.build());
            allUsedRecipeVars.add(usedR);
            usedRecipesByRole.computeIfAbsent(cand.role(), k -> new ArrayList<>()).add(usedR);
        }

        List<BoolVar> allUsedCuisineVars = new ArrayList<>();
        for (Map.Entry<String, List<BoolVar>> entry : varsByCuisine.entrySet()) {
            BoolVar usedC = model.newBoolVar("used_c_" + sanitizeName(entry.getKey()));
            varCount++;
            LinearExprBuilder sumExpr = LinearExpr.newBuilder();
            for (BoolVar xv : entry.getValue()) {
                model.addLessOrEqual(xv, usedC);
                sumExpr.add(xv);
            }
            model.addLessOrEqual(usedC, sumExpr.build());
            allUsedCuisineVars.add(usedC);
        }

        if (options.enforceVariety()) {
            Map<RecipeRole, Integer> requiredSlotCountsByRole = new EnumMap<>(RecipeRole.class);
            for (SlotDayRole s : orderedSlots) {
                if (s.required()) {
                    requiredSlotCountsByRole.merge(s.role(), 1, Integer::sum);
                }
            }
            for (Map.Entry<RecipeRole, List<BoolVar>> e : usedRecipesByRole.entrySet()) {
                int reqSlots = requiredSlotCountsByRole.getOrDefault(e.getKey(), 0);
                int available = e.getValue().size();
                if (reqSlots >= 2 && available >= 2 && input.windowDays() >= 2) {
                    int minReq = Math.min(options.minDistinctRecipesCap(input.minDistinctRecipesPerRole()),
                            Math.min(available, reqSlots));
                    if (minReq > 1) {
                        model.addGreaterOrEqual(
                                LinearExpr.sum(e.getValue().toArray(IntVar[]::new)),
                                minReq);
                    }
                }
            }
            if (allUsedCuisineVars.size() >= 2 && input.windowDays() >= 2) {
                int minCuisines = Math.min(options.minDistinctCuisinesCap(input.minDistinctCuisines()),
                        allUsedCuisineVars.size());
                if (minCuisines > 1) {
                    model.addGreaterOrEqual(
                            LinearExpr.sum(allUsedCuisineVars.toArray(IntVar[]::new)),
                            minCuisines);
                }
            }
        }

        // 5. Daily active cooking time cap (subtracts leftover reheats)
        if (options.enforceCookCap() && input.dailyCookCapMin() > 0) {
            for (int d = 0; d < input.windowDays(); d++) {
                LinearExprBuilder cookExpr = LinearExpr.newBuilder();
                boolean hasAny = false;
                for (SlotVars sv : slotVarsList) {
                    if (sv.slot().dayIndex() != d) {
                        continue;
                    }
                    for (CandidateSlotVar csv : sv.byRecipeId().values()) {
                        if (csv.candidate().cookMin() > 0) {
                            cookExpr.addTerm(csv.var(), csv.candidate().cookMin());
                            hasAny = true;
                        }
                    }
                }
                for (LeftoverTerm lt : leftoverCookSavingsByDay.getOrDefault(d, List.of())) {
                    if (lt.cookMin() > 0) {
                        cookExpr.addTerm(lt.var(), -lt.cookMin());
                    }
                }
                if (hasAny) {
                    model.addLessOrEqual(cookExpr.build(), input.dailyCookCapMin());
                }
            }
        }

        // 6. Optional daily nutrition bounds (disabled by default until full nutrition coverage)
        if (options.enforceNutrition() && props.nutrition().enabled()) {
            long minKcal = Math.round(props.nutrition().minDailyKcal() * input.householdServings().doubleValue());
            long maxKcal = Math.round(props.nutrition().maxDailyKcal() * input.householdServings().doubleValue());
            long minProtein = Math.round(props.nutrition().minDailyProteinG() * input.householdServings().doubleValue());
            for (int d = 0; d < input.windowDays(); d++) {
                LinearExprBuilder kcalExpr = LinearExpr.newBuilder();
                LinearExprBuilder protExpr = LinearExpr.newBuilder();
                boolean anyDaySlot = false;
                for (SlotVars sv : slotVarsList) {
                    if (sv.slot().dayIndex() != d) {
                        continue;
                    }
                    for (CandidateSlotVar csv : sv.byRecipeId().values()) {
                        kcalExpr.addTerm(csv.var(), csv.candidate().mealKcal());
                        protExpr.addTerm(csv.var(), csv.candidate().mealProteinG());
                        anyDaySlot = true;
                    }
                }
                if (anyDaySlot) {
                    LinearExpr dayKcal = kcalExpr.build();
                    model.addGreaterOrEqual(dayKcal, minKcal);
                    model.addLessOrEqual(dayKcal, maxKcal);
                    model.addGreaterOrEqual(protExpr.build(), minProtein);
                }
            }
        }

        // 7. Ingredient aggregation, fresh package rounding, staples integer scaling, and reuse flags
        Map<Long, IntVar> needVars = new LinkedHashMap<>();
        Map<Long, BoolVar> usedFreshVars = new LinkedHashMap<>();
        LinearExprBuilder freshPurchaseCostExpr = LinearExpr.newBuilder();
        LinearExprBuilder freshConsMilliExpr = LinearExpr.newBuilder();
        LinearExprBuilder staplesConsMilliExpr = LinearExpr.newBuilder();
        long freshPurchaseUpperBound = 0L;
        long staplesMilliUpperBound = 0L;

        for (IngredientSpec ing : input.ingredients()) {
            // Compute tight finite upper bound across slots using this ingredient
            int maxNeedG = 0;
            LinearExprBuilder needExpr = LinearExpr.newBuilder();
            boolean usedAnywhere = false;
            for (SlotVars sv : slotVarsList) {
                int slotMaxG = 0;
                for (CandidateSlotVar csv : sv.byRecipeId().values()) {
                    int g = csv.candidate().mealIngredientGrams().getOrDefault(ing.ingredientId(), 0);
                    if (g > 0) {
                        needExpr.addTerm(csv.var(), g);
                        slotMaxG = Math.max(slotMaxG, g);
                        usedAnywhere = true;
                    }
                }
                maxNeedG += slotMaxG;
            }
            if (!usedAnywhere || maxNeedG <= 0) {
                continue;
            }

            for (LeftoverIngTerm lit : leftoverIngSavingsByIngId.getOrDefault(ing.ingredientId(), List.of())) {
                needExpr.addTerm(lit.var(), -lit.savingG());
            }

            IntVar need = model.newIntVar(0L, maxNeedG, "need_i%d".formatted(ing.ingredientId()));
            varCount++;
            model.addEquality(need, needExpr.build());
            needVars.put(ing.ingredientId(), need);

            // Net needed grams above alreadyHave: netNeed = max(0, need - alreadyHave)
            IntVar netNeed;
            if (ing.alreadyHaveGrams() <= 0) {
                netNeed = need;
            } else {
                netNeed = model.newIntVar(0L, maxNeedG, "net_i%d".formatted(ing.ingredientId()));
                varCount++;
                model.addMaxEquality(netNeed, new LinearExpr[]{
                        LinearExpr.constant(0L),
                        LinearExpr.newBuilder().add(need).add(-ing.alreadyHaveGrams()).build()
                });
            }

            if (!ing.staple()) {
                BoolVar usedFresh = model.newBoolVar("used_fresh_i%d".formatted(ing.ingredientId()));
                varCount++;
                // Tight linking: need == 0 when usedFresh == 0, plus x <= usedFresh when no pantry stock offsets usage
                model.addLessOrEqual(need, LinearExpr.term(usedFresh, maxNeedG));
                if (ing.alreadyHaveGrams() <= 0) {
                    for (SlotVars sv : slotVarsList) {
                        for (CandidateSlotVar csv : sv.byRecipeId().values()) {
                            if (csv.candidate().mealIngredientGrams().getOrDefault(ing.ingredientId(), 0) > 0) {
                                model.addLessOrEqual(csv.var(), usedFresh);
                            }
                        }
                    }
                }
                usedFreshVars.put(ing.ingredientId(), usedFresh);

                // Package cover constraints: sum(n[i,k] * size[i,k]) >= need[i] - alreadyHave[i]
                List<PackageOption> opts = ing.freshPackages();
                LinearExprBuilder packGramExpr = LinearExpr.newBuilder();
                int netUpperG = Math.max(0, maxNeedG - ing.alreadyHaveGrams());
                long worstIngPurchaseCost = 0L;

                for (int k = 0; k < opts.size(); k++) {
                    PackageOption opt = opts.get(k);
                    int sizeG = Math.max(1, opt.sizeG());
                    int maxPacks = netUpperG == 0 ? 0 : (netUpperG + sizeG - 1) / sizeG + 1;
                    IntVar nVar = model.newIntVar(0L, maxPacks, "pkg_i%d_k%d".formatted(ing.ingredientId(), k));
                    varCount++;
                    packGramExpr.addTerm(nVar, sizeG);
                    freshPurchaseCostExpr.addTerm(nVar, opt.costPaise());
                    worstIngPurchaseCost = Math.max(worstIngPurchaseCost, (long) maxPacks * opt.costPaise());
                }
                freshPurchaseUpperBound += worstIngPurchaseCost;

                if (netUpperG > 0) {
                    model.addGreaterOrEqual(
                            LinearExpr.newBuilder().add(packGramExpr.build()).addTerm(need, -1L).build(),
                            -ing.alreadyHaveGrams());
                }
                freshConsMilliExpr.addTerm(netNeed, ing.unitPaisePerKg());
            } else {
                staplesConsMilliExpr.addTerm(netNeed, ing.unitPaisePerKg());
                staplesMilliUpperBound += (long) ing.unitPaisePerKg() * maxNeedG;
            }
        }

        IntVar freshPurchaseCostVar = model.newIntVar(0L, Math.max(0L, freshPurchaseUpperBound), "fresh_purchase_paise");
        varCount++;
        model.addEquality(freshPurchaseCostVar, freshPurchaseCostExpr.build());

        long maxStaplesCostPaise = (staplesMilliUpperBound + 999L) / 1000L;
        IntVar staplesCostPaiseVar = model.newIntVar(0L, Math.max(0L, maxStaplesCostPaise), "staples_cost_paise");
        varCount++;
        LinearExpr staplesMilliExpr = staplesConsMilliExpr.build();
        model.addGreaterOrEqual(LinearExpr.term(staplesCostPaiseVar, 1000L), staplesMilliExpr);
        model.addLessOrEqual(
                LinearExpr.term(staplesCostPaiseVar, 1000L),
                LinearExpr.newBuilder().add(staplesMilliExpr).add(999L).build());

        LinearExpr freshConsMilli = freshConsMilliExpr.build();
        LinearExpr totalConsMilli = LinearExpr.newBuilder().add(freshConsMilli).add(staplesMilliExpr).build();

        // 8. Budget constraints (exact paise or millipaise integer arithmetic, no division):
        // Fresh purchases fit inside fresh window budget; combined fresh + staples consumption fits total window budget.
        IntVar freshSlackVar = null;
        IntVar totalSlackVar = null;

        if (options.enforceBudget() && !options.relaxBudgetWithSlack()) {
            model.addLessOrEqual(freshPurchaseCostVar, input.freshBudgetPaise());
            model.addLessOrEqual(totalConsMilli, input.totalBudgetPaise() * 1000L);
        } else if (options.enforceBudget() && options.relaxBudgetWithSlack()) {
            long maxGap = Math.max(10_000_000L, freshPurchaseUpperBound + maxStaplesCostPaise + 100_000L);
            freshSlackVar = model.newIntVar(0L, maxGap, "fresh_budget_slack");
            totalSlackVar = model.newIntVar(0L, maxGap, "total_budget_slack");
            varCount += 2;

            model.addLessOrEqual(
                    LinearExpr.newBuilder().add(freshPurchaseCostVar).addTerm(freshSlackVar, -1L).build(),
                    input.freshBudgetPaise());
            model.addLessOrEqual(
                    LinearExpr.newBuilder().add(totalConsMilli).addTerm(totalSlackVar, -1000L).build(),
                    input.totalBudgetPaise() * 1000L);
        }

        // 9. Objective function
        OptimizationProperties.ObjectiveWeights w = props.weights();
        LinearExprBuilder objective = LinearExpr.newBuilder();

        for (SlotVars sv : slotVarsList) {
            for (CandidateSlotVar csv : sv.byRecipeId().values()) {
                long prefTerm = w.preference() * (csv.candidate().score() * 100L);
                if (prefTerm != 0L) {
                    objective.addTerm(csv.var(), prefTerm);
                }
            }
        }
        for (BoolVar ur : allUsedRecipeVars) {
            objective.addTerm(ur, w.variety());
        }
        for (BoolVar uc : allUsedCuisineVars) {
            objective.addTerm(uc, w.variety());
        }
        for (BoolVar uf : usedFreshVars.values()) {
            objective.addTerm(uf, -w.freshReusePenalty());
        }
        objective.addTerm(freshPurchaseCostVar, -w.totalCost());
        objective.addTerm(staplesCostPaiseVar, -w.totalCost());

        if (freshSlackVar != null) {
            objective.addTerm(freshSlackVar, -BUDGET_SLACK_PENALTY_PER_PAISE);
            objective.addTerm(totalSlackVar, -BUDGET_SLACK_PENALTY_PER_PAISE);
        }

        model.maximize(objective.build());

        return new BuiltModel(
                model,
                slotVarsList,
                leftoverVars,
                freshPurchaseCostVar,
                staplesCostPaiseVar,
                freshSlackVar,
                null,
                totalSlackVar,
                needVars,
                usedFreshVars,
                orderedSlots.size(),
                activeCandidateIds.size(),
                varCount,
                List.of());
    }

    public List<GreedyPlanner.PlannedSlotEntry> extractEntries(
            BuiltModel built,
            CpSolver solver,
            BigDecimal householdServings) {
        List<GreedyPlanner.PlannedSlotEntry> entries = new ArrayList<>();
        for (SlotVars sv : built.slotVars()) {
            SlotDayRole slot = sv.slot();
            for (CandidateSlotVar csv : sv.byRecipeId().values()) {
                if (solver.value(csv.var()) == 1L) {
                    CandidateRecipe cand = csv.candidate();
                    boolean isLeftover = false;
                    if (slot.slot() == MealType.DINNER
                            && (slot.role() == RecipeRole.DAL_OR_PROTEIN || slot.role() == RecipeRole.SABZI)) {
                        BoolVar lvVar = built.leftoverVars().get(
                                new LeftoverKey(slot.dayIndex(), slot.role(), cand.recipeId()));
                        if (lvVar != null && solver.value(lvVar) == 1L) {
                            isLeftover = true;
                        }
                    }
                    entries.add(new GreedyPlanner.PlannedSlotEntry(
                            slot.date(),
                            slot.slot(),
                            slot.role(),
                            cand.recipeRef(),
                            householdServings,
                            isLeftover,
                            slot.required()));
                    break;
                }
            }
        }
        return entries;
    }

    /**
     * Evaluates any entry list under the exact same scaled integer objective used by CP-SAT for apples-to-apples comparisons.
     */
    public long computeSelectionObjective(
            OptimizationInput input,
            List<GreedyPlanner.PlannedSlotEntry> entries,
            OptimizationProperties props) {
        Map<Long, CandidateRecipe> byId = new LinkedHashMap<>();
        for (CandidateRecipe c : input.candidates()) {
            byId.putIfAbsent(c.recipeId(), c);
        }
        Map<Long, IngredientSpec> ingById = new LinkedHashMap<>();
        for (IngredientSpec spec : input.ingredients()) {
            ingById.put(spec.ingredientId(), spec);
        }

        OptimizationProperties.ObjectiveWeights w = props.weights();
        long obj = 0L;
        Set<Long> distinctRecipes = new HashSet<>();
        Set<String> distinctCuisines = new HashSet<>();
        Map<Long, Integer> needG = new HashMap<>();

        for (GreedyPlanner.PlannedSlotEntry entry : entries) {
            CandidateRecipe cand = byId.get(entry.recipe().getId());
            if (cand == null) {
                continue;
            }
            obj += w.preference() * (cand.score() * 100L);
            distinctRecipes.add(cand.recipeId());
            String cuisine = normalizeCuisine(cand.cuisine());
            if (cuisine != null) {
                distinctCuisines.add(cuisine);
            }
            for (Map.Entry<Long, Integer> ingEntry : cand.mealIngredientGrams().entrySet()) {
                needG.merge(ingEntry.getKey(), ingEntry.getValue(), Integer::sum);
            }
            if (entry.leftover()) {
                for (Map.Entry<Long, Integer> sav : cand.leftoverSavingGrams().entrySet()) {
                    needG.merge(sav.getKey(), -sav.getValue(), Integer::sum);
                }
            }
        }

        obj += w.variety() * (distinctRecipes.size() + distinctCuisines.size());

        long freshPurchaseCost = 0L;
        long staplesMilliPaise = 0L;
        long usedFreshCount = 0L;

        for (Map.Entry<Long, Integer> e : needG.entrySet()) {
            int needed = Math.max(0, e.getValue());
            if (needed == 0) {
                continue;
            }
            IngredientSpec spec = ingById.get(e.getKey());
            if (spec == null) {
                continue;
            }
            int net = Math.max(0, needed - spec.alreadyHaveGrams());
            if (!spec.staple()) {
                usedFreshCount++;
                freshPurchaseCost += minPackageCost(net, spec.freshPackages());
            } else {
                staplesMilliPaise += (long) net * spec.unitPaisePerKg();
            }
        }

        long staplesPaise = (staplesMilliPaise + 999L) / 1000L;
        obj -= w.freshReusePenalty() * usedFreshCount;
        obj -= w.totalCost() * (freshPurchaseCost + staplesPaise);
        return obj;
    }

    private static long minPackageCost(int netGrams, List<PackageOption> options) {
        if (netGrams <= 0 || options.isEmpty()) {
            return 0L;
        }
        if (options.size() == 1) {
            PackageOption only = options.get(0);
            int size = Math.max(1, only.sizeG());
            int packs = (netGrams + size - 1) / size;
            return (long) packs * only.costPaise();
        }
        int maxSize = options.stream().mapToInt(PackageOption::sizeG).max().orElse(1);
        int limit = netGrams + maxSize;
        long[] dp = new long[limit + 1];
        java.util.Arrays.fill(dp, Long.MAX_VALUE / 4);
        dp[0] = 0L;
        for (PackageOption opt : options) {
            int sz = Math.max(1, opt.sizeG());
            for (int w = sz; w <= limit; w++) {
                dp[w] = Math.min(dp[w], dp[w - sz] + opt.costPaise());
            }
        }
        long best = Long.MAX_VALUE;
        for (int w = netGrams; w <= limit; w++) {
            best = Math.min(best, dp[w]);
        }
        return best;
    }

    private static String normalizeCuisine(String cuisine) {
        if (cuisine == null || cuisine.isBlank()) {
            return null;
        }
        return cuisine.trim().toLowerCase(Locale.ROOT);
    }

    private static String sanitizeName(String value) {
        return value.replaceAll("[^a-zA-Z0-9_]", "_");
    }

    public record ModelBuildOptions(
            boolean enforceBudget,
            boolean enforceRepeatsAndConsecutive,
            boolean enforceVariety,
            boolean enforceCookCap,
            boolean enforceNutrition,
            boolean relaxBudgetWithSlack,
            Integer maxRecipesPerRoleCap,
            Integer maxCuisinesCap) {

        public static ModelBuildOptions strict() {
            return new ModelBuildOptions(true, true, true, true, true, false, null, null);
        }

        public static ModelBuildOptions relaxedVarietyOnly() {
            return new ModelBuildOptions(true, true, false, true, true, false, null, null);
        }

        public static ModelBuildOptions budgetSlackOnly() {
            return new ModelBuildOptions(true, true, true, true, true, true, null, null);
        }

        public int minDistinctRecipesCap(int configured) {
            return maxRecipesPerRoleCap == null ? configured : Math.min(configured, maxRecipesPerRoleCap);
        }

        public int minDistinctCuisinesCap(int configured) {
            return maxCuisinesCap == null ? configured : Math.min(configured, maxCuisinesCap);
        }
    }

    public record CandidateSlotVar(CandidateRecipe candidate, BoolVar var) {
    }

    public record SlotVars(SlotDayRole slot, SlotKey key, Map<Long, CandidateSlotVar> byRecipeId) {
    }

    public record LeftoverKey(int dayIndex, RecipeRole role, Long recipeId) {
    }

    private record LeftoverTerm(BoolVar var, int cookMin) {
    }

    private record LeftoverIngTerm(BoolVar var, int savingG) {
    }

    public record BuiltModel(
            CpModel model,
            List<SlotVars> slotVars,
            Map<LeftoverKey, BoolVar> leftoverVars,
            IntVar freshPurchaseCostVar,
            IntVar staplesCostPaiseVar,
            IntVar freshSlackPaiseVar,
            IntVar staplesSlackPaiseVar,
            IntVar totalSlackPaiseVar,
            Map<Long, IntVar> needVarsByIngredientId,
            Map<Long, BoolVar> usedFreshByIngredientId,
            int slotCount,
            int candidateCount,
            int variableCount,
            List<String> unfillableSlots) {

        static BuiltModel unfillable(List<String> unfillableSlots, int candidateCount) {
            return new BuiltModel(
                    null, List.of(), Map.of(), null, null, null, null, null,
                    Map.of(), Map.of(), 0, candidateCount, 0, unfillableSlots);
        }

        public boolean hasUnfillableSlots() {
            return !unfillableSlots.isEmpty();
        }
    }
}

