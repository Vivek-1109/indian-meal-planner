package com.indianmealplanner.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.indianmealplanner.common.error.ErrorCode;
import com.indianmealplanner.common.error.ProblemDetailFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Ensures Spring Security 401 and 403 responses use the shared RFC 9457 ProblemDetail format.
 */
@Component
public class SecurityProblemSupport implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ProblemDetailFactory problemDetailFactory;
    private final ObjectMapper objectMapper;

    public SecurityProblemSupport(ProblemDetailFactory problemDetailFactory, ObjectMapper objectMapper) {
        this.problemDetailFactory = problemDetailFactory;
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        Object customDetail = request.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_ATTRIBUTE);
        String detail = customDetail instanceof String message
                ? message
                : "Valid Bearer authentication token is required";
        writeProblem(response, request, ErrorCode.UNAUTHORIZED, detail);
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        writeProblem(
                response,
                request,
                ErrorCode.FORBIDDEN,
                "You do not have permission to access this resource");
    }

    private void writeProblem(
            HttpServletResponse response,
            HttpServletRequest request,
            ErrorCode errorCode,
            String detail) throws IOException {
        ProblemDetail problem = problemDetailFactory.create(errorCode, detail, request);
        response.setStatus(errorCode.getStatus().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), problem);
    }
}

