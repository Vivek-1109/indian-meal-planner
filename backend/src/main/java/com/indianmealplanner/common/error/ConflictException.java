package com.indianmealplanner.common.error;

/**
 * Thrown when creating or modifying a resource violates uniqueness or state invariants.
 */
public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(ErrorCode.CONFLICT, message);
    }
}

