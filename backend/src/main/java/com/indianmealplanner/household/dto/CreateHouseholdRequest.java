package com.indianmealplanner.household.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for creating a new household owned by the authenticated user.
 */
public record CreateHouseholdRequest(
        @NotBlank(message = "Household name is required")
        @Size(min = 2, max = 120, message = "Household name must be between 2 and 120 characters")
        String name,

        @Size(max = 120, message = "Location must not exceed 120 characters")
        String location) {
}

