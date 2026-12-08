package com.indianmealplanner.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.indianmealplanner.auth.security.JwtProperties;
import com.indianmealplanner.auth.security.JwtService;
import com.indianmealplanner.user.model.User;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String TEST_SECRET = "unit-test-secret-key-at-least-32-bytes-long";

    @Test
    void rejectsShortSecretOnConstruction() {
        JwtProperties shortProps = new JwtProperties("too-short", 3600, "indian-meal-planner");
        assertThatThrownBy(() -> new JwtService(shortProps, Clock.systemUTC()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 32 UTF-8 bytes");
    }

    @Test
    void generatesAndParsesValidTokenDeterministically() throws Exception {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);
        JwtProperties props = new JwtProperties(TEST_SECRET, 3600, "indian-meal-planner");
        JwtService jwtService = new JwtService(props, fixedClock);

        User user = createTestUserWithId(42L, "student@example.com", "Aarav Sharma");
        String token = jwtService.generateAccessToken(user);

        JwtService.ParsedToken parsed = jwtService.parseAndValidate(token);
        assertThat(parsed.userId()).isEqualTo(42L);
        assertThat(parsed.email()).isEqualTo("student@example.com");
    }

    @Test
    void rejectsExpiredTokenAfterExpirationWindow() throws Exception {
        AtomicReference<Instant> currentInstant = new AtomicReference<>(Instant.parse("2026-12-07T10:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentInstant.get();
            }
        };

        JwtProperties props = new JwtProperties(TEST_SECRET, 60, "indian-meal-planner");
        JwtService jwtService = new JwtService(props, mutableClock);
        User user = createTestUserWithId(7L, "aarav@example.com", "Aarav");

        String token = jwtService.generateAccessToken(user);
        currentInstant.set(Instant.parse("2026-12-07T10:01:05Z"));

        assertThatThrownBy(() -> jwtService.parseAndValidate(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void rejectsTokenSignedWithDifferentSecretOrIssuer() throws Exception {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);
        JwtService issuerService = new JwtService(
                new JwtProperties(TEST_SECRET, 3600, "indian-meal-planner"),
                fixedClock);
        JwtService differentSecretService = new JwtService(
                new JwtProperties("another-completely-different-32-byte-secret-key", 3600, "indian-meal-planner"),
                fixedClock);
        JwtService differentIssuerService = new JwtService(
                new JwtProperties(TEST_SECRET, 3600, "other-issuer"),
                fixedClock);

        User user = createTestUserWithId(11L, "user@example.com", "Test User");
        String token = issuerService.generateAccessToken(user);

        assertThatThrownBy(() -> differentSecretService.parseAndValidate(token))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> differentIssuerService.parseAndValidate(token))
                .isInstanceOf(JwtException.class);
    }

    private static User createTestUserWithId(Long id, String email, String fullName) throws Exception {
        User user = new User(email, "$2a$10$hash", fullName);
        Field idField = User.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(user, id);
        return user;
    }
}

