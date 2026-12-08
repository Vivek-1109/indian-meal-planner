package com.indianmealplanner.household.dto;

import com.indianmealplanner.household.model.MemberAgeGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for adding a member to an existing household.
 */
public record AddHouseholdMemberRequest(
        @NotBlank(message = "Display name is required")
        @Size(min = 1, max = 100, message = "Display name must be between 1 and 100 characters")
        String displayName,

        MemberAgeGroup ageGroup,

        boolean primary,

        Boolean linkCurrentUser) {
}

