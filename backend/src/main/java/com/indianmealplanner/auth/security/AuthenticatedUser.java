package com.indianmealplanner.auth.security;

/**
 * Lightweight authenticated principal placed into the Spring Security context.
 */
public record AuthenticatedUser(Long userId, String email) {
}

