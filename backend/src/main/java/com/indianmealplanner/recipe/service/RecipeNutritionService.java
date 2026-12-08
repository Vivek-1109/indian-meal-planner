package com.indianmealplanner.recipe.service;

import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.nutrition.model.IngredientNutrition;
import com.indianmealplanner.nutrition.model.NutritionBasis;
import com.indianmealplanner.nutrition.repository.IngredientNutritionRepository;
import com.indianmealplanner.nutrition.service.NutritionImporter;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes per-serving nutrition from RAW_EDIBLE ingredient values and edible_yield_pct.
 */
@Service
@Transactional(readOnly = true)
public class RecipeNutritionService {

    public static final BigDecimal COVERAGE_WARNING_THRESHOLD_PCT = new BigDecimal("90.0");
    public static final String RAW_BASIS_DISCLAIMER =
            "Values represent raw edible ingredients before cooking losses.";

    private final IngredientNutritionRepository nutritionRepository;

    public RecipeNutritionService(IngredientNutritionRepository nutritionRepository) {
        this.nutritionRepository = nutritionRepository;
    }

    public RecipeNutritionSummary computePerServing(Recipe recipe, List<RecipeIngredient> lines) {
        List<RecipeIngredient> targetLines = lines.stream().filter(l -> !l.isOptional()).toList();
        if (targetLines.isEmpty()) {
            targetLines = lines;
        }
        if (targetLines.isEmpty()) {
            return new RecipeNutritionSummary(
                    List.of(), BigDecimal.ZERO, List.of(), RAW_BASIS_DISCLAIMER,
                    "Recipe has no ingredients; nutrition cannot be computed.");
        }

        List<Long> ingredientIds = targetLines.stream()
                .map(l -> l.getIngredient().getId())
                .distinct()
                .toList();

        Map<Long, List<IngredientNutrition>> nutritionByIng = nutritionRepository
                .findAllByIngredientIdInAndBasisWithNutrient(ingredientIds, NutritionBasis.RAW_EDIBLE)
                .stream()
                .collect(Collectors.groupingBy(n -> n.getIngredient().getId()));

        BigDecimal totalWeightG = BigDecimal.ZERO;
        BigDecimal coveredWeightG = BigDecimal.ZERO;
        List<String> missingIngredients = new ArrayList<>();
        Map<String, NutrientAccumulator> accumulators = new LinkedHashMap<>();

        for (RecipeIngredient line : targetLines) {
            Ingredient ing = line.getIngredient();
            BigDecimal lineRawPerServingG = line.getQtyG()
                    .divide(recipe.getBaseServings(), 6, RoundingMode.HALF_UP);
            totalWeightG = totalWeightG.add(lineRawPerServingG);

            List<IngredientNutrition> rawRows = nutritionByIng.getOrDefault(ing.getId(), List.of());
            if (rawRows.isEmpty()) {
                missingIngredients.add(ing.getName());
                continue;
            }
            coveredWeightG = coveredWeightG.add(lineRawPerServingG);

            Map<String, IngredientNutrition> preferredByCode = selectPreferredSourcePerNutrient(rawRows);
            BigDecimal edibleFactor = BigDecimal.valueOf(ing.getEdibleYieldPct())
                    .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
            BigDecimal ediblePerServingG = lineRawPerServingG.multiply(edibleFactor);
            BigDecimal hundredths = ediblePerServingG.divide(BigDecimal.valueOf(100), 8, RoundingMode.HALF_UP);

            for (IngredientNutrition row : preferredByCode.values()) {
                String code = row.getNutrient().getCode();
                BigDecimal contribution = row.getPer100g().multiply(hundredths);
                accumulators.compute(code, (k, acc) -> acc == null
                        ? new NutrientAccumulator(
                                code, row.getNutrient().getName(), row.getNutrient().getUnit(), contribution)
                        : acc.add(contribution));
            }
        }

        BigDecimal coveragePct = totalWeightG.compareTo(BigDecimal.ZERO) > 0
                ? coveredWeightG.multiply(BigDecimal.valueOf(100))
                        .divide(totalWeightG, 1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        List<NutrientValue> nutrients = accumulators.values().stream()
                .map(acc -> new NutrientValue(
                        acc.code(),
                        acc.name(),
                        acc.unit(),
                        acc.amount().setScale(2, RoundingMode.HALF_UP)))
                .toList();

        String warning = coveragePct.compareTo(COVERAGE_WARNING_THRESHOLD_PCT) < 0
                ? "Nutrition coverage is %.1f%% (< 90%%); missing RAW_EDIBLE data for: %s"
                        .formatted(coveragePct, String.join(", ", missingIngredients))
                : null;

        return new RecipeNutritionSummary(
                nutrients,
                coveragePct,
                missingIngredients.stream().distinct().toList(),
                RAW_BASIS_DISCLAIMER,
                warning);
    }

    private static Map<String, IngredientNutrition> selectPreferredSourcePerNutrient(
            List<IngredientNutrition> rows) {
        Map<String, IngredientNutrition> selected = new LinkedHashMap<>();
        for (IngredientNutrition row : rows) {
            String code = row.getNutrient().getCode();
            IngredientNutrition existing = selected.get(code);
            if (existing == null || sourceRank(row.getSource()) < sourceRank(existing.getSource())) {
                selected.put(code, row);
            }
        }
        return selected;
    }

    private static int sourceRank(String source) {
        if (NutritionImporter.SOURCE_IFCT_2017.equals(source)) {
            return 0;
        }
        return 1;
    }

    private record NutrientAccumulator(String code, String name, String unit, BigDecimal amount) {
        NutrientAccumulator add(BigDecimal delta) {
            return new NutrientAccumulator(code, name, unit, amount.add(delta));
        }
    }

    public record NutrientValue(String code, String name, String unit, BigDecimal perServingAmount) {
    }

    public record RecipeNutritionSummary(
            List<NutrientValue> perServingNutrients,
            BigDecimal coveragePct,
            List<String> missingNutritionIngredients,
            String basisNote,
            String warning) {
    }
}

