package com.indianmealplanner.household.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating an owned household's display name and city/location.
 */
public record UpdateHouseholdRequest(
        @NotBlank(message = "Household name is required")
        @Size(max = 120, message = "Household name must not exceed 120 characters")
        String name,

        @Size(max = 120, message = "Location must not exceed 120 characters")
        String location) {
}

