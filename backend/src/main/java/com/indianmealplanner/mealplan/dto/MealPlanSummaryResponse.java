package com.indianmealplanner.mealplan.dto;

import com.indianmealplanner.mealplan.model.MealPlanStatus;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Summary item returned when listing household meal plans for ledger and history views.
 */
public record MealPlanSummaryResponse(
        Long id,
        Long householdId,
        LocalDate startDate,
        LocalDate endDate,
        MealPlanStatus status,
        String algorithmVersion,
        long windowBudgetPaise,
        long freshBudgetPaise,
        long estConsumptionCostPaise,
        long freshConsumptionCostPaise,
        long staplesConsumptionCostPaise,
        long purchaseCostPaise,
        Instant createdAt) {
}

