package com.indianmealplanner.household.dto;

import java.time.Instant;
import java.util.List;

/**
 * Public representation of a household and its current members.
 */
public record HouseholdResponse(
        Long id,
        String name,
        String location,
        Long ownerUserId,
        Instant createdAt,
        List<HouseholdMemberResponse> members) {
}

