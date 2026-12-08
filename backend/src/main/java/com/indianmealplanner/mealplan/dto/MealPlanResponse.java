package com.indianmealplanner.mealplan.dto;

import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.mealplan.model.MealPlanStatus;
import com.indianmealplanner.optimization.model.PlanningAlgorithm;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Full meal plan response covering both feasible plans and structured INFEASIBLE diagnostics.
 */
public record MealPlanResponse(
        Long id,
        Long householdId,
        LocalDate startDate,
        LocalDate endDate,
        MealPlanStatus status,
        String algorithmVersion,
        PlanningAlgorithm algorithmUsed,
        String solverStatus,
        Double objective,
        Double gapPercent,
        long runtimeMs,
        Long greedyCostPaise,
        long windowBudgetPaise,
        long freshBudgetPaise,
        long estConsumptionCostPaise,
        long freshConsumptionCostPaise,
        long staplesConsumptionCostPaise,
        long purchaseCostPaise,
        Long estConsumptionCostRangeLowPaise,
        Long estConsumptionCostRangeHighPaise,
        boolean anyMissingPrice,
        List<DailyCostDto> dailyCosts,
        List<MealPlanItemDto> items,
        List<RuleEngine.RoleBottleneck> bottlenecks,
        InfeasibilityReport infeasibility,
        Instant createdAt) {

    public record DailyCostDto(
            LocalDate planDate,
            long estConsumptionCostPaise,
            Long costRangeLowPaise,
            Long costRangeHighPaise,
            boolean anyMissingPrice) {
    }

    public record MealPlanItemDto(
            Long id,
            LocalDate planDate,
            MealType slot,
            RecipeRole role,
            Long recipeId,
            String recipeSlug,
            String recipeName,
            String cuisine,
            BigDecimal servings,
            boolean leftover,
            int cookMin,
            short spiceLevel,
            boolean allergenDataComplete) {
    }

    public record InfeasibilityReport(
            long shortfallPaise,
            BigDecimal shortfallRupees,
            List<String> unfillableSlots,
            List<RuleEngine.RoleBottleneck> bottlenecks,
            List<String> bindingConstraints,
            List<String> suggestedFixes) {

        public InfeasibilityReport(
                long shortfallPaise,
                BigDecimal shortfallRupees,
                List<String> unfillableSlots,
                List<RuleEngine.RoleBottleneck> bottlenecks,
                List<String> suggestedFixes) {
            this(shortfallPaise, shortfallRupees, unfillableSlots, bottlenecks, List.of(), suggestedFixes);
        }
    }
}

