package com.indianmealplanner.budget.dto;

import java.time.LocalDate;

/**
 * Monthly budget ledger snapshot showing total, fresh/staples split, spent, committed, and remaining balances.
 */
public record MonthlyBudgetResponse(
        Long id,
        Long householdId,
        LocalDate month,
        long totalPaise,
        short staplesSharePct,
        long monthlyFreshAllocationPaise,
        long monthlyStaplesAllocationPaise,
        long spentPaise,
        long committedPaise,
        long remainingPaise,
        long remainingFreshPaise,
        long remainingStaplesPaise) {
}

