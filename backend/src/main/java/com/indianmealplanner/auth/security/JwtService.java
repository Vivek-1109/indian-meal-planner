package com.indianmealplanner.auth.security;

import com.indianmealplanner.user.model.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/**
 * Issues and verifies HMAC-SHA256 JWT access tokens using an injectable UTC clock.
 */
@Service
public class JwtService {

    private static final int MIN_SECRET_BYTES = 32;
    private static final String EMAIL_CLAIM = "email";

    private final SecretKey signingKey;
    private final JwtProperties properties;
    private final Clock clock;

    public JwtService(JwtProperties properties, Clock clock) {
        byte[] keyBytes = properties.secret().getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException(
                    "app.jwt.secret must be at least %d UTF-8 bytes for HS256 signing".formatted(MIN_SECRET_BYTES));
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.properties = properties;
        this.clock = clock;
    }

    public String generateAccessToken(User user) {
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plusSeconds(properties.expirationSeconds());
        return Jwts.builder()
                .issuer(properties.issuer())
                .subject(String.valueOf(user.getId()))
                .claim(EMAIL_CLAIM, user.getEmail())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();
    }

    public ParsedToken parseAndValidate(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(properties.issuer())
                .clock(() -> Date.from(Instant.now(clock)))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String subject = claims.getSubject();
        String email = claims.get(EMAIL_CLAIM, String.class);
        if (subject == null || email == null) {
            throw new JwtException("Token missing required subject or email claim");
        }
        try {
            return new ParsedToken(Long.parseLong(subject), email);
        } catch (NumberFormatException ex) {
            throw new JwtException("Token subject is not a valid user ID", ex);
        }
    }

    public long getExpirationSeconds() {
        return properties.expirationSeconds();
    }

    public record ParsedToken(Long userId, String email) {
    }
}

