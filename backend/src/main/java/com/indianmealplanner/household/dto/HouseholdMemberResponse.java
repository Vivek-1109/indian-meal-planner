package com.indianmealplanner.household.dto;

import com.indianmealplanner.household.model.MemberAgeGroup;
import java.time.Instant;

/**
 * Public representation of a household member.
 */
public record HouseholdMemberResponse(
        Long id,
        Long householdId,
        Long linkedUserId,
        String displayName,
        MemberAgeGroup ageGroup,
        boolean primary,
        Instant createdAt) {
}

