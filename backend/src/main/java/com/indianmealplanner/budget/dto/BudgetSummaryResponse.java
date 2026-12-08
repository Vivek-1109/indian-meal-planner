package com.indianmealplanner.budget.dto;

import java.time.LocalDate;

/**
 * Extended monthly budget ledger summary including elapsed/remaining days and per-bucket breakdowns.
 */
public record BudgetSummaryResponse(
        Long id,
        Long householdId,
        LocalDate month,
        String yearMonth,
        long totalPaise,
        short staplesSharePct,
        long monthlyFreshAllocationPaise,
        long monthlyStaplesAllocationPaise,
        long spentPaise,
        long committedPaise,
        long remainingPaise,
        long freshSpentPaise,
        long freshCommittedPaise,
        long remainingFreshPaise,
        long staplesSpentPaise,
        long staplesCommittedPaise,
        long remainingStaplesPaise,
        int daysInMonth,
        int daysElapsed,
        int daysLeft,
        long dailyRemainingAllowancePaise) {
}

