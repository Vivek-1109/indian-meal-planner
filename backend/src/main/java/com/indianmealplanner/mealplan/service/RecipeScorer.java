package com.indianmealplanner.mealplan.service;

import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.nutrition.model.IngredientNutrition;
import com.indianmealplanner.nutrition.model.NutritionBasis;
import com.indianmealplanner.nutrition.repository.IngredientNutritionRepository;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deterministic 0-to-100 preference and nutrition scorer. Budget is intentionally excluded from scoring.
 */
@Service
@Transactional(readOnly = true)
public class RecipeScorer {

    private final PlanningProperties planningProperties;
    private final IngredientNutritionRepository nutritionRepository;

    public RecipeScorer(
            PlanningProperties planningProperties,
            IngredientNutritionRepository nutritionRepository) {
        this.planningProperties = planningProperties;
        this.nutritionRepository = nutritionRepository;
    }

    public Map<Long, Integer> scoreAll(
            List<Recipe> eligibleRecipes,
            Map<Long, List<RecipeIngredient>> linesByRecipeId,
            RuleEngine.EffectiveConstraints constraints,
            Set<Long> nonStrictDislikedIngredientIds) {
        if (eligibleRecipes.isEmpty()) {
            return Map.of();
        }

        Set<Long> allIngredientIds = linesByRecipeId.values().stream()
                .flatMap(List::stream)
                .map(ri -> ri.getIngredient().getId())
                .collect(Collectors.toSet());

        Map<Long, List<IngredientNutrition>> nutritionByIngredient = allIngredientIds.isEmpty()
                ? Map.of()
                : nutritionRepository
                        .findAllByIngredientIdInAndBasisWithNutrient(allIngredientIds, NutritionBasis.RAW_EDIBLE)
                        .stream()
                        .collect(Collectors.groupingBy(n -> n.getIngredient().getId()));

        Map<Long, Integer> scores = new HashMap<>();
        for (Recipe recipe : eligibleRecipes) {
            List<RecipeIngredient> lines = linesByRecipeId.getOrDefault(recipe.getId(), List.of());
            scores.put(recipe.getId(), scoreRecipe(
                    recipe, lines, constraints, nonStrictDislikedIngredientIds, nutritionByIngredient));
        }
        return scores;
    }

    public int scoreRecipe(
            Recipe recipe,
            List<RecipeIngredient> lines,
            RuleEngine.EffectiveConstraints constraints,
            Set<Long> nonStrictDislikedIngredientIds,
            Map<Long, List<IngredientNutrition>> nutritionByIngredient) {
        PlanningProperties.ScoringWeights weights = planningProperties.scoring();

        int cuisineScore = computeCuisineScore(recipe, constraints.likedCuisines(), weights.cuisineMatchWeight());
        int spiceScore = computeSpiceScore(recipe.getSpiceLevel(), constraints.maxSpice(), weights.spiceMatchWeight());
        int easeScore = computeEaseScore(recipe.getTotalMin(), weights.cookingEaseWeight());
        int nutritionScore = computeNutritionScore(recipe, lines, nutritionByIngredient, weights.nutritionFitWeight());
        int dislikeScore = computeDislikeScore(
                lines, nonStrictDislikedIngredientIds, weights.dislikeBaseWeight(), weights.dislikePenaltyPerMatch());

        int total = cuisineScore + spiceScore + easeScore + nutritionScore + dislikeScore;
        return Math.max(0, Math.min(100, total));
    }

    private static int computeCuisineScore(Recipe recipe, List<String> likedCuisines, int weight) {
        if (likedCuisines == null || likedCuisines.isEmpty()) {
            return weight / 2;
        }
        boolean matches = likedCuisines.stream()
                .anyMatch(c -> c.equalsIgnoreCase(recipe.getCuisine()));
        return matches ? weight : Math.max(0, weight / 6);
    }

    private static int computeSpiceScore(short spiceLevel, short maxSpice, int weight) {
        if (spiceLevel > maxSpice) {
            return 0;
        }
        int diff = Math.max(0, maxSpice - spiceLevel);
        return Math.max(weight / 3, weight - diff * 3);
    }

    private static int computeEaseScore(int totalMin, int weight) {
        if (totalMin <= 20) {
            return weight;
        }
        if (totalMin >= 90) {
            return Math.max(1, weight / 5);
        }
        double ratio = (90.0 - totalMin) / 70.0;
        return Math.max(1, (int) Math.round((weight / 5.0) + ratio * (weight * 4.0 / 5.0)));
    }

    private static int computeNutritionScore(
            Recipe recipe,
            List<RecipeIngredient> lines,
            Map<Long, List<IngredientNutrition>> nutritionByIngredient,
            int weight) {
        BigDecimal proteinG = BigDecimal.ZERO;
        BigDecimal fiberG = BigDecimal.ZERO;
        boolean anyNutrition = false;

        for (RecipeIngredient line : lines) {
            if (line.isOptional()) {
                continue;
            }
            List<IngredientNutrition> rows = nutritionByIngredient.getOrDefault(
                    line.getIngredient().getId(), List.of());
            if (rows.isEmpty()) {
                continue;
            }
            anyNutrition = true;
            BigDecimal edibleFactor = BigDecimal.valueOf(line.getIngredient().getEdibleYieldPct())
                    .divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
            BigDecimal perServingHundredths = line.getQtyG()
                    .divide(recipe.getBaseServings(), 6, RoundingMode.HALF_UP)
                    .multiply(edibleFactor)
                    .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);

            for (IngredientNutrition row : rows) {
                String code = row.getNutrient().getCode();
                if ("PROTEIN_G".equals(code)) {
                    proteinG = proteinG.add(row.getPer100g().multiply(perServingHundredths));
                    break;
                }
            }
            for (IngredientNutrition row : rows) {
                String code = row.getNutrient().getCode();
                if ("FIBER_G".equals(code)) {
                    fiberG = fiberG.add(row.getPer100g().multiply(perServingHundredths));
                    break;
                }
            }
        }

        if (!anyNutrition) {
            return weight / 2;
        }
        int proteinPoints = proteinG.compareTo(new BigDecimal("8")) >= 0
                ? (weight * 8 / 15)
                : (proteinG.compareTo(new BigDecimal("4")) >= 0 ? (weight * 5 / 15) : (weight * 2 / 15));
        int fiberPoints = fiberG.compareTo(new BigDecimal("4")) >= 0
                ? (weight * 7 / 15)
                : (fiberG.compareTo(new BigDecimal("2")) >= 0 ? (weight * 4 / 15) : (weight * 1 / 15));
        return Math.min(weight, proteinPoints + fiberPoints);
    }

    private static int computeDislikeScore(
            List<RecipeIngredient> lines,
            Set<Long> nonStrictDislikedIngredientIds,
            int baseWeight,
            int penaltyPerMatch) {
        if (nonStrictDislikedIngredientIds == null || nonStrictDislikedIngredientIds.isEmpty()) {
            return baseWeight;
        }
        long matches = lines.stream()
                .map(l -> l.getIngredient().getId())
                .distinct()
                .filter(nonStrictDislikedIngredientIds::contains)
                .count();
        return Math.max(0, baseWeight - (int) (matches * penaltyPerMatch));
    }
}

