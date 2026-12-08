package com.indianmealplanner.common.error;

/**
 * Thrown when authentication fails due to invalid credentials or missing/invalid tokens.
 */
public class UnauthorizedException extends ApiException {

    public UnauthorizedException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }

    public UnauthorizedException(String message) {
        super(ErrorCode.UNAUTHORIZED, message);
    }
}

