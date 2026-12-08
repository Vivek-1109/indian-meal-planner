package com.indianmealplanner.common.error;

/**
 * Thrown when an authenticated user attempts to access or modify another household's resources.
 */
public class ForbiddenAccessException extends ApiException {

    public ForbiddenAccessException(String message) {
        super(ErrorCode.FORBIDDEN, message);
    }
}

