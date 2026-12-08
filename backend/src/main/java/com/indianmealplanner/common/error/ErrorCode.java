package com.indianmealplanner.common.error;

import org.springframework.http.HttpStatus;

/**
 * Canonical machine-readable error codes returned across all REST error responses.
 */
public enum ErrorCode {

    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "validation-error", "Validation Failed"),
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "bad-request", "Bad Request"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "unauthorized", "Authentication Required"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "invalid-credentials", "Invalid Credentials"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "forbidden", "Access Denied"),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "resource-not-found", "Resource Not Found"),
    CONFLICT(HttpStatus.CONFLICT, "conflict", "Conflict"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Internal Server Error");

    private final HttpStatus status;
    private final String slug;
    private final String title;

    ErrorCode(HttpStatus status, String slug, String title) {
        this.status = status;
        this.slug = slug;
        this.title = title;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getSlug() {
        return slug;
    }

    public String getTitle() {
        return title;
    }
}

