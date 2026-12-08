package com.indianmealplanner.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-07T10:15:30Z"), ZoneOffset.UTC);
        handler = new GlobalExceptionHandler(new ProblemDetailFactory(fixedClock));
        request = new MockHttpServletRequest("POST", "/api/v1/households");
    }

    @Test
    void mapsApiExceptionToProblemDetailWithCodeAndTimestamp() {
        ResponseEntity<ProblemDetail> response = handler.handleApiException(
                new ForbiddenAccessException("You do not have access to this household"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ProblemDetail body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.getTitle()).isEqualTo("Access Denied");
        assertThat(body.getDetail()).isEqualTo("You do not have access to this household");
        assertThat(body.getInstance().toString()).isEqualTo("/api/v1/households");
        assertThat(body.getProperties()).containsEntry("code", "FORBIDDEN");
        assertThat(body.getProperties()).containsEntry("timestamp", "2026-12-07T10:15:30Z");
    }

    @Test
    void mapsDataIntegrityViolationToConflictWithoutSqlLeak() {
        ResponseEntity<ProblemDetail> response = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("ERROR: duplicate key value violates unique constraint uq_users_email"),
                request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ProblemDetail body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.getDetail()).doesNotContain("uq_users_email");
        assertThat(body.getProperties()).containsEntry("code", "CONFLICT");
    }

    @Test
    void mapsUnexpectedExceptionTo500WithoutInternalDetails() {
        ResponseEntity<ProblemDetail> response = handler.handleUnexpected(
                new IllegalStateException("sensitive internal state"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        ProblemDetail body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.getDetail()).isEqualTo("An unexpected error occurred");
        assertThat(body.getProperties()).containsEntry("code", "INTERNAL_ERROR");
    }

    @Test
    void problemDetailFactoryIncludesFieldErrorsWhenPresent() {
        ProblemDetailFactory factory = new ProblemDetailFactory(
                Clock.fixed(Instant.parse("2026-12-07T10:15:30Z"), ZoneOffset.UTC));
        ProblemDetail problem = factory.create(
                ErrorCode.VALIDATION_ERROR,
                "Request validation failed",
                request,
                List.of(new FieldValidationError("email", "Email must be valid")));

        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getProperties()).containsKey("fieldErrors");
    }
}

