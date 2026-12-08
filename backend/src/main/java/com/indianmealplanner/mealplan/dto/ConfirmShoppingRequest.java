package com.indianmealplanner.mealplan.dto;

import jakarta.validation.constraints.PositiveOrZero;

/**
 * Optional actual receipt spend override when confirming a saved plan as shopped.
 */
public record ConfirmShoppingRequest(
        @PositiveOrZero(message = "actualSpentPaise must be >= 0")
        Long actualSpentPaise) {
}

