package com.indianmealplanner.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.indianmealplanner.auth.dto.AuthResponse;
import com.indianmealplanner.auth.dto.LoginRequest;
import com.indianmealplanner.auth.dto.RegisterRequest;
import com.indianmealplanner.auth.security.JwtService;
import com.indianmealplanner.auth.service.AuthService;
import com.indianmealplanner.common.error.ConflictException;
import com.indianmealplanner.common.error.ErrorCode;
import com.indianmealplanner.common.error.UnauthorizedException;
import com.indianmealplanner.user.dto.UserProfileResponse;
import com.indianmealplanner.user.model.User;
import com.indianmealplanner.user.service.UserService;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserService userService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userService, passwordEncoder, jwtService);
    }

    @Test
    void registerNormalizesEmailEncodesPasswordAndIssuesBearerToken() throws Exception {
        RegisterRequest request = new RegisterRequest("  Aarav@Example.COM ", "Password123!", "Aarav Sharma");
        User saved = createUser(1L, "aarav@example.com", "encoded-hash", "Aarav Sharma", true);

        when(userService.existsByEmail("aarav@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Password123!")).thenReturn("encoded-hash");
        when(userService.createUser("aarav@example.com", "encoded-hash", "Aarav Sharma")).thenReturn(saved);
        when(jwtService.generateAccessToken(saved)).thenReturn("jwt-token");
        when(jwtService.getExpirationSeconds()).thenReturn(3600L);
        when(userService.toProfileResponse(saved))
                .thenReturn(new UserProfileResponse(1L, "aarav@example.com", "Aarav Sharma", Instant.now()));

        AuthResponse response = authService.register(request);

        assertThat(response.accessToken()).isEqualTo("jwt-token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresInSeconds()).isEqualTo(3600L);
        assertThat(response.user().email()).isEqualTo("aarav@example.com");
        verify(userService).createUser("aarav@example.com", "encoded-hash", "Aarav Sharma");
    }

    @Test
    void registerThrowsConflictWhenEmailAlreadyExists() {
        when(userService.existsByEmail("aarav@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("Aarav@Example.com", "Password123!", "Aarav")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void loginRejectsWrongPasswordWithInvalidCredentials() throws Exception {
        User existing = createUser(1L, "aarav@example.com", "encoded-hash", "Aarav", true);
        when(userService.findByEmail("aarav@example.com")).thenReturn(Optional.of(existing));
        when(passwordEncoder.matches("wrong-pass", "encoded-hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("aarav@example.com", "wrong-pass")))
                .isInstanceOf(UnauthorizedException.class)
                .satisfies(ex -> assertThat(((UnauthorizedException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.INVALID_CREDENTIALS));
    }

    @Test
    void loginRejectsDisabledUser() throws Exception {
        User disabled = createUser(2L, "disabled@example.com", "encoded-hash", "Disabled", false);
        when(userService.findByEmail("disabled@example.com")).thenReturn(Optional.of(disabled));

        assertThatThrownBy(() -> authService.login(new LoginRequest("disabled@example.com", "Password123!")))
                .isInstanceOf(UnauthorizedException.class);
    }

    private static User createUser(
            Long id, String email, String hash, String name, boolean enabled) throws Exception {
        User user = new User(email, hash, name);
        setField(user, "id", id);
        setField(user, "enabled", enabled);
        return user;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}

