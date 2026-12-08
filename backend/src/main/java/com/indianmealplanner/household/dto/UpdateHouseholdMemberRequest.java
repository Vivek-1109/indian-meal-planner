package com.indianmealplanner.household.dto;

import com.indianmealplanner.household.model.MemberAgeGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating a household member's display name or age group.
 */
public record UpdateHouseholdMemberRequest(
        @NotBlank(message = "Display name is required")
        @Size(max = 100, message = "Display name must not exceed 100 characters")
        String displayName,

        @NotNull(message = "Age group is required")
        MemberAgeGroup ageGroup) {
}

