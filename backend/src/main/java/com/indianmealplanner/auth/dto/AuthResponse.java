package com.indianmealplanner.auth.dto;

import com.indianmealplanner.user.dto.UserProfileResponse;

/**
 * Response returned upon successful registration or login.
 */
public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        UserProfileResponse user) {
}

