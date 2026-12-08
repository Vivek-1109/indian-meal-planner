package com.indianmealplanner.optimization.service;

import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.grocery.service.GroceryEngine;
import com.indianmealplanner.mealplan.service.GreedyPlanner;
import com.indianmealplanner.optimization.model.PlanningAlgorithm;
import com.indianmealplanner.optimization.model.SolverStatus;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Full outcome of a CP-SAT or fallback optimization solve including solver telemetry and diagnostics.
 */
public record OptimizationResult(
        boolean feasible,
        PlanningAlgorithm algorithmUsed,
        SolverStatus solverStatus,
        String algorithmVersion,
        Double objectiveValue,
        Double bestBound,
        Double gapPercent,
        long runtimeMs,
        int candidateCount,
        int variableCount,
        String inputHash,
        Long greedyCostPaise,
        List<GreedyPlanner.PlannedSlotEntry> entries,
        GroceryEngine.GroceryPlanResult grocery,
        InfeasibilityDiagnosis diagnosis,
        RuleEngine.FilterResult filterResult,
        Map<Long, Integer> recipeScores,
        Map<Long, PlanningPriceResponse> priceSnapshot,
        BigDecimal householdServings,
        Long seed) {

    public record InfeasibilityDiagnosis(
            long shortfallPaise,
            List<String> unfillableSlots,
            List<RuleEngine.RoleBottleneck> bottlenecks,
            List<String> bindingConstraints,
            List<String> suggestedFixes) {
    }
}

