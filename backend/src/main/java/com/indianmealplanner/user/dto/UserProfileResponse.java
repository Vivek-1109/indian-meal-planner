package com.indianmealplanner.user.dto;

import java.time.Instant;

/**
 * Public account profile returned for the currently authenticated user.
 */
public record UserProfileResponse(
        Long id,
        String email,
        String fullName,
        Instant createdAt) {
}

