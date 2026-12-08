package com.indianmealplanner.grocery.service;

import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.model.PriceConfidence;
import com.indianmealplanner.pricing.model.PriceObservation;
import com.indianmealplanner.pricing.model.PriceSourceType;
import com.indianmealplanner.pricing.repository.PriceObservationRepository;
import com.indianmealplanner.pricing.service.PriceService;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.ScalingType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aggregates meal plan ingredient quantities, subtracts already-have pantry stock, rounds up to real package
 * sizes (or documented loose increments), and calculates both consumption and purchase costs.
 */
@Service
@Transactional(readOnly = true)
public class GroceryEngine {

    private final PriceService priceService;
    private final PriceObservationRepository observationRepository;
    private final PlanningProperties planningProperties;

    public GroceryEngine(
            PriceService priceService,
            PriceObservationRepository observationRepository,
            PlanningProperties planningProperties) {
        this.priceService = priceService;
        this.observationRepository = observationRepository;
        this.planningProperties = planningProperties;
    }

    public GroceryPlanResult computeGroceryList(
            List<PlannedRecipeServings> plannedMeals,
            Map<Long, BigDecimal> alreadyHaveGramsByIngredient,
            Long locationId,
            LocalDate asOfDate,
            Map<Long, PlanningPriceResponse> priceCache) {
        Map<Long, IngredientAccumulator> byIngredient = new LinkedHashMap<>();

        for (PlannedRecipeServings meal : plannedMeals) {
            List<RecipeIngredient> targetLines = meal.lines().stream()
                    .filter(l -> !l.isOptional())
                    .toList();
            if (targetLines.isEmpty()) {
                targetLines = meal.lines();
            }
            for (RecipeIngredient line : targetLines) {
                BigDecimal scaledG;
                if (meal.leftover()) {
                    // Carryover dinner reuses one 2x batch cook started at lunch: linear portions remain 1x per meal,
                    // while SUBLINEAR seasonings scale across the 2x batch rather than two separate pots.
                    BigDecimal oneMealG = scaleQuantity(
                            line.getQtyG(),
                            meal.recipe().getBaseServings(),
                            meal.servings(),
                            line.getScalingType(),
                            planningProperties.sublinearExponent());
                    BigDecimal twoMealG = scaleQuantity(
                            line.getQtyG(),
                            meal.recipe().getBaseServings(),
                            meal.servings().multiply(BigDecimal.valueOf(2)),
                            line.getScalingType(),
                            planningProperties.sublinearExponent());
                    scaledG = twoMealG.subtract(oneMealG).max(BigDecimal.ZERO).setScale(3, RoundingMode.HALF_UP);
                } else {
                    scaledG = scaleQuantity(
                            line.getQtyG(),
                            meal.recipe().getBaseServings(),
                            meal.servings(),
                            line.getScalingType(),
                            planningProperties.sublinearExponent());
                }
                byIngredient.compute(line.getIngredient().getId(), (id, acc) -> acc == null
                        ? new IngredientAccumulator(line.getIngredient(), scaledG)
                        : acc.add(scaledG));
            }
        }

        List<GroceryLine> lines = new ArrayList<>();
        long freshConsumptionPaise = 0L;
        long staplesConsumptionPaise = 0L;
        long freshPurchasePaise = 0L;
        long staplesPurchasePaise = 0L;
        boolean anyMissingPrice = false;

        List<IngredientAccumulator> sorted = byIngredient.values().stream()
                .sorted(Comparator
                        .comparing((IngredientAccumulator a) -> a.ingredient().isStaple())
                        .thenComparing(a -> a.ingredient().getName()))
                .toList();

        for (IngredientAccumulator acc : sorted) {
            Ingredient ing = acc.ingredient();
            BigDecimal neededG = acc.neededG().setScale(3, RoundingMode.HALF_UP);
            BigDecimal alreadyHaveG = alreadyHaveGramsByIngredient != null
                    ? alreadyHaveGramsByIngredient.getOrDefault(ing.getId(), BigDecimal.ZERO)
                            .max(BigDecimal.ZERO)
                            .setScale(3, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            BigDecimal netNeededG = neededG.subtract(alreadyHaveG).max(BigDecimal.ZERO);

            PlanningPriceResponse price = priceCache.computeIfAbsent(
                    ing.getId(),
                    id -> priceService.getPlanningPrice(id, locationId, asOfDate));

            int unitPaisePerKg = resolveConservativePaisePerKg(price);
            if (price.priceMissing()) {
                anyMissingPrice = true;
            }

            List<PackageSpec> packageOptions = resolvePackageSpecs(ing, asOfDate);
            int ceilNetG = netNeededG.compareTo(BigDecimal.ZERO) == 0
                    ? 0
                    : netNeededG.setScale(0, RoundingMode.CEILING).intValueExact();

            PackagePurchase purchase = selectOptimalPackages(ceilNetG, packageOptions, unitPaisePerKg);
            int packages = purchase.packages();
            int packageSizeG = purchase.primaryPackageSizeG();
            int qtyToBuyG = purchase.qtyToBuyG();
            boolean looseAssumed = packageOptions.get(0).looseAssumed();

            int consumptionCostPaise = computeCostPaise(netNeededG, unitPaisePerKg);
            int purchaseCostPaise = purchase.purchaseCostPaise();

            boolean excessPerishableWarning = false;
            if (ing.isPerishable() && qtyToBuyG > ceilNetG) {
                int excessG = qtyToBuyG - ceilNetG;
                if (excessG >= planningProperties.perishableExcessMinG()
                        || (ceilNetG > 0 && qtyToBuyG >= ceilNetG * 2)) {
                    excessPerishableWarning = true;
                }
            }

            if (ing.isStaple()) {
                staplesConsumptionPaise += consumptionCostPaise;
                staplesPurchasePaise += purchaseCostPaise;
            } else {
                freshConsumptionPaise += consumptionCostPaise;
                freshPurchasePaise += purchaseCostPaise;
            }

            lines.add(new GroceryLine(
                    ing.getId(),
                    ing.getName(),
                    ing.isStaple(),
                    ing.isPerishable(),
                    neededG,
                    alreadyHaveG,
                    qtyToBuyG,
                    packages,
                    packageSizeG,
                    purchaseCostPaise,
                    consumptionCostPaise,
                    price.confidence(),
                    price.rangeLowPaisePerKg(),
                    price.rangeHighPaisePerKg(),
                    looseAssumed,
                    excessPerishableWarning));
        }

        return new GroceryPlanResult(
                lines,
                freshConsumptionPaise,
                staplesConsumptionPaise,
                freshConsumptionPaise + staplesConsumptionPaise,
                freshPurchasePaise,
                staplesPurchasePaise,
                freshPurchasePaise + staplesPurchasePaise,
                anyMissingPrice);
    }

    public static BigDecimal scaleQuantity(
            BigDecimal baseQtyG,
            BigDecimal baseServings,
            BigDecimal targetServings,
            ScalingType scalingType,
            double sublinearExponent) {
        double ratio = targetServings.doubleValue() / baseServings.doubleValue();
        double factor = scalingType == ScalingType.SUBLINEAR
                ? Math.pow(ratio, sublinearExponent)
                : ratio;
        return BigDecimal.valueOf(baseQtyG.doubleValue() * factor)
                .setScale(3, RoundingMode.HALF_UP);
    }

    public List<PackageSpec> resolvePackageSpecs(Ingredient ing, LocalDate asOfDate) {
        List<PriceObservation> obs = observationRepository.findAllForIngredientUpTo(ing.getId(), asOfDate);
        Map<Integer, PackageSpec> bySize = new LinkedHashMap<>();
        for (PriceObservation po : obs) {
            if ((po.getSourceType() == PriceSourceType.MANUAL
                    || po.getSourceType() == PriceSourceType.VENDOR_VERIFIED
                    || po.getSourceType() == PriceSourceType.USER_ENTERED)
                    && po.getPackageQtyG() > 0) {
                bySize.putIfAbsent(po.getPackageQtyG(), new PackageSpec(po.getPackageQtyG(), false, po.getPricePaise()));
            }
        }
        if (!bySize.isEmpty()) {
            return List.copyOf(bySize.values());
        }
        int looseIncrement = ing.isStaple()
                ? planningProperties.looseStapleIncrementG()
                : planningProperties.looseFreshIncrementG();
        return List.of(new PackageSpec(looseIncrement, true, null));
    }

    private static PackagePurchase selectOptimalPackages(
            int ceilNetG, List<PackageSpec> options, int unitPaisePerKg) {
        PackageSpec primary = options.get(0);
        if (ceilNetG <= 0) {
            return new PackagePurchase(0, primary.packageSizeG(), 0, 0);
        }
        if (options.size() == 1) {
            int pkgSize = primary.packageSizeG();
            int packages = (ceilNetG + pkgSize - 1) / pkgSize;
            int qtyToBuyG = packages * pkgSize;
            int cost = computeCostPaise(BigDecimal.valueOf(qtyToBuyG), unitPaisePerKg);
            return new PackagePurchase(packages, pkgSize, qtyToBuyG, cost);
        }
        // Multi-package minimum-cost cover via bounded knapsack DP
        int maxPkg = options.stream().mapToInt(PackageSpec::packageSizeG).max().orElse(primary.packageSizeG());
        int limit = ceilNetG + maxPkg;
        long[] minCost = new long[limit + 1];
        int[] minPacks = new int[limit + 1];
        int[] lastOptionIdx = new int[limit + 1];
        java.util.Arrays.fill(minCost, Long.MAX_VALUE / 4);
        java.util.Arrays.fill(minPacks, Integer.MAX_VALUE / 4);
        java.util.Arrays.fill(lastOptionIdx, -1);
        minCost[0] = 0;
        minPacks[0] = 0;

        for (int idx = 0; idx < options.size(); idx++) {
            PackageSpec opt = options.get(idx);
            int size = opt.packageSizeG();
            long optCost = opt.observedPackPricePaise() != null
                    ? opt.observedPackPricePaise()
                    : computeCostPaise(BigDecimal.valueOf(size), unitPaisePerKg);
            for (int w = size; w <= limit; w++) {
                long candCost = minCost[w - size] + optCost;
                int candPacks = minPacks[w - size] + 1;
                if (candCost < minCost[w] || (candCost == minCost[w] && candPacks < minPacks[w])) {
                    minCost[w] = candCost;
                    minPacks[w] = candPacks;
                    lastOptionIdx[w] = idx;
                }
            }
        }

        int bestW = -1;
        long bestCost = Long.MAX_VALUE;
        for (int w = ceilNetG; w <= limit; w++) {
            if (minCost[w] < bestCost || (minCost[w] == bestCost && bestW >= 0 && w < bestW)) {
                bestCost = minCost[w];
                bestW = w;
            }
        }
        int effectiveSize = bestW > 0 && lastOptionIdx[bestW] >= 0
                ? options.get(lastOptionIdx[bestW]).packageSizeG()
                : primary.packageSizeG();
        int packCount = bestW > 0 ? minPacks[bestW] : (ceilNetG + primary.packageSizeG() - 1) / primary.packageSizeG();
        int totalQty = bestW > 0 ? bestW : packCount * primary.packageSizeG();
        int totalCost = bestW > 0 ? (int) Math.min(Integer.MAX_VALUE, bestCost)
                : computeCostPaise(BigDecimal.valueOf(totalQty), unitPaisePerKg);
        return new PackagePurchase(packCount, effectiveSize, totalQty, totalCost);
    }

    public static int resolveConservativePaisePerKg(PlanningPriceResponse price) {
        if (!price.priceMissing() && price.pricePerKgPaise() != null) {
            return price.pricePerKgPaise();
        }
        if (price.rangeHighPaisePerKg() != null) {
            return price.rangeHighPaisePerKg();
        }
        return 0;
    }

    private static int computeCostPaise(BigDecimal grams, int paisePerKg) {
        if (paisePerKg <= 0 || grams.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        return grams.multiply(BigDecimal.valueOf(paisePerKg))
                .divide(BigDecimal.valueOf(1_000), 0, RoundingMode.HALF_UP)
                .intValueExact();
    }

    public record PackageSpec(int packageSizeG, boolean looseAssumed, Integer observedPackPricePaise) {
    }

    private record PackagePurchase(int packages, int primaryPackageSizeG, int qtyToBuyG, int purchaseCostPaise) {
    }

    private record IngredientAccumulator(Ingredient ingredient, BigDecimal neededG) {
        IngredientAccumulator add(BigDecimal delta) {
            return new IngredientAccumulator(ingredient, neededG.add(delta));
        }
    }

    public record PlannedRecipeServings(
            Recipe recipe,
            BigDecimal servings,
            List<RecipeIngredient> lines,
            boolean leftover) {

        public PlannedRecipeServings(Recipe recipe, BigDecimal servings, List<RecipeIngredient> lines) {
            this(recipe, servings, lines, false);
        }
    }

    public record GroceryLine(
            Long ingredientId,
            String ingredientName,
            boolean staple,
            boolean perishable,
            BigDecimal qtyNeededG,
            BigDecimal alreadyHaveG,
            int qtyToBuyG,
            int packages,
            int packageSizeG,
            int purchaseCostPaise,
            int consumptionCostPaise,
            PriceConfidence confidence,
            Integer priceRangeLowPaisePerKg,
            Integer priceRangeHighPaisePerKg,
            boolean looseAssumed,
            boolean excessPerishableWarning) {
    }

    public record GroceryPlanResult(
            List<GroceryLine> lines,
            long freshConsumptionCostPaise,
            long staplesConsumptionCostPaise,
            long totalConsumptionCostPaise,
            long freshPurchaseCostPaise,
            long staplesPurchaseCostPaise,
            long totalPurchaseCostPaise,
            boolean hasMissingPrices) {
    }
}

