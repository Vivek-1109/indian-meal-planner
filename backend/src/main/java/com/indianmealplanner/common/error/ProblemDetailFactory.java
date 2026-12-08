package com.indianmealplanner.common.error;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/**
 * Builds consistent RFC 9457 {@link ProblemDetail} payloads across MVC and security layers.
 */
@Component
public class ProblemDetailFactory {

    private static final String ERROR_TYPE_BASE = "https://indianmealplanner.local/errors/";

    private final Clock clock;

    public ProblemDetailFactory(Clock clock) {
        this.clock = clock;
    }

    public ProblemDetail create(ErrorCode errorCode, String detail, HttpServletRequest request) {
        return create(errorCode, detail, request, null);
    }

    public ProblemDetail create(
            ErrorCode errorCode,
            String detail,
            HttpServletRequest request,
            List<FieldValidationError> fieldErrors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(errorCode.getStatus(), detail);
        problem.setType(URI.create(ERROR_TYPE_BASE + errorCode.getSlug()));
        problem.setTitle(errorCode.getTitle());
        if (request != null && request.getRequestURI() != null) {
            problem.setInstance(URI.create(request.getRequestURI()));
        }
        problem.setProperty("code", errorCode.name());
        problem.setProperty("timestamp", Instant.now(clock).toString());
        if (fieldErrors != null && !fieldErrors.isEmpty()) {
            problem.setProperty("fieldErrors", fieldErrors);
        }
        return problem;
    }
}

