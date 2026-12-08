package com.indianmealplanner.budget.dto;

import java.time.LocalDate;

/**
 * Pre-generation window budget allowance preview calculated by the server ledger engine.
 */
public record WindowBudgetPreviewResponse(
        Long householdId,
        LocalDate startDate,
        LocalDate endDate,
        long windowDays,
        long freshBudgetPaise,
        long staplesBudgetPaise,
        long totalBudgetPaise) {
}

