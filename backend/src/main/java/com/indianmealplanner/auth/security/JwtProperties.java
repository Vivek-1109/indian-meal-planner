package com.indianmealplanner.auth.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Validated configuration properties for JWT signing and verification.
 */
@Validated
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        @NotBlank(message = "JWT secret must be configured")
        String secret,
        @Positive(message = "JWT expirationSeconds must be positive")
        long expirationSeconds,
        @NotBlank(message = "JWT issuer must be configured")
        String issuer) {
}

