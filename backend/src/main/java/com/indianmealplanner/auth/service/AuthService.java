package com.indianmealplanner.auth.service;

import com.indianmealplanner.auth.dto.AuthResponse;
import com.indianmealplanner.auth.dto.LoginRequest;
import com.indianmealplanner.auth.dto.RegisterRequest;
import com.indianmealplanner.auth.security.JwtService;
import com.indianmealplanner.common.error.ConflictException;
import com.indianmealplanner.common.error.ErrorCode;
import com.indianmealplanner.common.error.UnauthorizedException;
import com.indianmealplanner.user.model.User;
import com.indianmealplanner.user.service.UserService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles account registration, password verification, and JWT token issuance.
 */
@Service
public class AuthService {

    private static final String TOKEN_TYPE_BEARER = "Bearer";

    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserService userService, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = User.normalizeEmail(request.email());
        if (userService.existsByEmail(normalizedEmail)) {
            throw new ConflictException("An account with this email already exists");
        }

        String passwordHash = passwordEncoder.encode(request.password());
        User saved;
        try {
            saved = userService.createUser(normalizedEmail, passwordHash, request.fullName());
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("An account with this email already exists");
        }
        return issueTokenResponse(saved);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        User user = userService.findByEmail(request.email())
                .filter(User::isEnabled)
                .orElseThrow(() -> new UnauthorizedException(
                        ErrorCode.INVALID_CREDENTIALS, "Invalid email or password"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException(
                    ErrorCode.INVALID_CREDENTIALS, "Invalid email or password");
        }
        return issueTokenResponse(user);
    }

    private AuthResponse issueTokenResponse(User user) {
        String token = jwtService.generateAccessToken(user);
        return new AuthResponse(
                token,
                TOKEN_TYPE_BEARER,
                jwtService.getExpirationSeconds(),
                userService.toProfileResponse(user));
    }
}

