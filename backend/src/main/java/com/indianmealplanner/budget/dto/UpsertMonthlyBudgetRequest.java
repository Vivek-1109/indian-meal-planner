package com.indianmealplanner.budget.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Request payload to create or update a monthly food budget (in integer paise).
 */
public record UpsertMonthlyBudgetRequest(
        @NotNull(message = "totalPaise is required")
        @Positive(message = "totalPaise must be positive")
        Long totalPaise,

        @Min(value = 0, message = "staplesSharePct must be between 0 and 100")
        @Max(value = 100, message = "staplesSharePct must be between 0 and 100")
        Short staplesSharePct) {
}

