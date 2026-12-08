package com.indianmealplanner.recipe.service;

import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.model.PriceConfidence;
import com.indianmealplanner.pricing.service.PriceService;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes per-serving consumption cost ranges from {@link PriceService}, withholding exact totals if any price is missing.
 */
@Service
@Transactional(readOnly = true)
public class RecipeCostService {

    private final PriceService priceService;

    public RecipeCostService(PriceService priceService) {
        this.priceService = priceService;
    }

    public RecipeCostSummary computePerServingCost(
            Recipe recipe,
            List<RecipeIngredient> lines,
            Long locationId,
            LocalDate asOfDate) {
        List<RecipeIngredient> targetLines = lines.stream().filter(l -> !l.isOptional()).toList();
        if (targetLines.isEmpty()) {
            targetLines = lines;
        }

        long exactSumPaise = 0L;
        long lowSumPaise = 0L;
        long highSumPaise = 0L;
        boolean anyLowPresent = false;
        boolean anyHighPresent = false;
        PriceConfidence weakest = PriceConfidence.HIGH;
        List<String> missingPriceIngredients = new ArrayList<>();

        for (RecipeIngredient line : targetLines) {
            PlanningPriceResponse price = priceService.getPlanningPrice(
                    line.getIngredient().getId(), locationId, asOfDate);

            BigDecimal gramsPerServing = line.getQtyG()
                    .divide(recipe.getBaseServings(), 6, RoundingMode.HALF_UP);

            weakest = minConfidence(weakest, price.confidence());

            if (price.rangeLowPaisePerKg() != null) {
                lowSumPaise += computeLinePaise(gramsPerServing, price.rangeLowPaisePerKg());
                anyLowPresent = true;
            }
            if (price.rangeHighPaisePerKg() != null) {
                highSumPaise += computeLinePaise(gramsPerServing, price.rangeHighPaisePerKg());
                anyHighPresent = true;
            }

            if (price.priceMissing() || price.pricePerKgPaise() == null) {
                missingPriceIngredients.add(line.getIngredient().getName());
            } else {
                exactSumPaise += computeLinePaise(gramsPerServing, price.pricePerKgPaise());
            }
        }

        boolean anyMissing = !missingPriceIngredients.isEmpty();
        Integer estimatedExact = anyMissing ? null : Math.toIntExact(exactSumPaise);
        Integer rangeLow = anyLowPresent ? Math.toIntExact(lowSumPaise) : null;
        Integer rangeHigh = anyHighPresent ? Math.toIntExact(highSumPaise) : null;
        String warning = anyMissing
                ? "Exact per-serving cost withheld because prices are missing for: "
                        + String.join(", ", missingPriceIngredients.stream().distinct().toList())
                : null;

        return new RecipeCostSummary(
                asOfDate,
                estimatedExact,
                rangeLow,
                rangeHigh,
                anyMissing ? PriceConfidence.NONE : weakest,
                missingPriceIngredients.stream().distinct().toList(),
                warning);
    }

    private static long computeLinePaise(BigDecimal gramsPerServing, int paisePerKg) {
        return gramsPerServing
                .multiply(BigDecimal.valueOf(paisePerKg))
                .divide(BigDecimal.valueOf(1_000), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    private static PriceConfidence minConfidence(PriceConfidence a, PriceConfidence b) {
        return rank(a) <= rank(b) ? a : b;
    }

    private static int rank(PriceConfidence c) {
        return switch (c) {
            case NONE -> 0;
            case LOW -> 1;
            case MEDIUM -> 2;
            case HIGH -> 3;
        };
    }

    public record RecipeCostSummary(
            LocalDate asOfDate,
            Integer estimatedCostPaise,
            Integer rangeLowPaise,
            Integer rangeHighPaise,
            PriceConfidence weakestConfidence,
            List<String> missingPriceIngredients,
            String warning) {
    }
}

