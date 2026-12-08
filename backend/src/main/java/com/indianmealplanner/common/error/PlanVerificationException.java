package com.indianmealplanner.common.error;

/**
 * Thrown when {@link com.indianmealplanner.dietary.service.PlanVerifier} detects any safety or constraint violation.
 */
public class PlanVerificationException extends ApiException {

    public PlanVerificationException(String message) {
        super(ErrorCode.FORBIDDEN, message);
    }
}

