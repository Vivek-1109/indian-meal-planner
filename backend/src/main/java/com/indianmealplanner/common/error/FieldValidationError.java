package com.indianmealplanner.common.error;

/**
 * Represents a single bean-validation error on a request field.
 */
public record FieldValidationError(String field, String message) {
}

