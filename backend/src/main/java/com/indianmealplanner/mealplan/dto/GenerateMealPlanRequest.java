package com.indianmealplanner.mealplan.dto;

import com.indianmealplanner.optimization.model.PlanningAlgorithm;
import com.indianmealplanner.recipe.model.MealType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Request payload for generating a 1-to-31 day meal plan.
 */
public record GenerateMealPlanRequest(
        @NotNull(message = "householdId is required")
        Long householdId,

        @NotNull(message = "startDate is required")
        LocalDate startDate,

        @NotNull(message = "endDate is required")
        LocalDate endDate,

        List<MealType> slots,

        @Valid ConstraintsOverride constraints,

        @Valid List<AlreadyHaveItem> alreadyHave,

        String location,

        LocalDate asOfDate,

        Long seed,

        PlanningAlgorithm algorithm) {

    public GenerateMealPlanRequest(
            Long householdId,
            LocalDate startDate,
            LocalDate endDate,
            List<MealType> slots,
            ConstraintsOverride constraints,
            List<AlreadyHaveItem> alreadyHave,
            String location,
            LocalDate asOfDate,
            Long seed) {
        this(householdId, startDate, endDate, slots, constraints, alreadyHave, location, asOfDate, seed, null);
    }

    public record ConstraintsOverride(
            List<String> likedCuisines,
            @Min(1) @Max(5) Short maxSpice,
            @Min(1) Integer maxCookMin,
            List<String> equipment,
            @Min(1) @Max(31) Short maxRepeatsPerWindow) {
    }

    public record AlreadyHaveItem(
            @NotNull Long ingredientId,
            @NotNull @Positive BigDecimal qtyG) {
    }
}

