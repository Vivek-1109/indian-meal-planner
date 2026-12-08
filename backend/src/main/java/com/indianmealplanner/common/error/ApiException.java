package com.indianmealplanner.common.error;

/**
 * Base domain exception carrying an {@link ErrorCode} for uniform REST error mapping.
 */
public abstract class ApiException extends RuntimeException {

    private final ErrorCode errorCode;

    protected ApiException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}

