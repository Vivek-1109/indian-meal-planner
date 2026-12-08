package com.indianmealplanner.common.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Translates domain, validation, and infrastructure exceptions into a single RFC 9457 ProblemDetail format.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ProblemDetailFactory problemDetailFactory;

    public GlobalExceptionHandler(ProblemDetailFactory problemDetailFactory) {
        this.problemDetailFactory = problemDetailFactory;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
        ErrorCode errorCode = ex.getErrorCode();
        ProblemDetail problem = problemDetailFactory.create(errorCode, ex.getMessage(), request);
        return ResponseEntity.status(errorCode.getStatus()).body(problem);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException ex, HttpServletRequest request) {
        List<FieldValidationError> errors = ex.getConstraintViolations().stream()
                .map(v -> new FieldValidationError(v.getPropertyPath().toString(), v.getMessage()))
                .sorted(Comparator.comparing(FieldValidationError::field).thenComparing(FieldValidationError::message))
                .toList();
        ProblemDetail problem = problemDetailFactory.create(
                ErrorCode.VALIDATION_ERROR, "Request validation failed", request, errors);
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        String detail = "Invalid value for parameter '%s'".formatted(ex.getName());
        ProblemDetail problem = problemDetailFactory.create(ErrorCode.BAD_REQUEST, detail, request);
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrityViolation(
            DataIntegrityViolationException ex, HttpServletRequest request) {
        log.debug("Data integrity violation on {}", request.getRequestURI(), ex);
        ProblemDetail problem = problemDetailFactory.create(
                ErrorCode.CONFLICT, "The request conflicts with existing data", request);
        return ResponseEntity.status(ErrorCode.CONFLICT.getStatus()).body(problem);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception processing {}", request.getRequestURI(), ex);
        ProblemDetail problem = problemDetailFactory.create(
                ErrorCode.INTERNAL_ERROR, "An unexpected error occurred", request);
        return ResponseEntity.internalServerError().body(problem);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        List<FieldValidationError> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> new FieldValidationError(
                        err.getField(),
                        err.getDefaultMessage() != null ? err.getDefaultMessage() : "Invalid value"))
                .sorted(Comparator.comparing(FieldValidationError::field).thenComparing(FieldValidationError::message))
                .toList();
        ProblemDetail problem = problemDetailFactory.create(
                ErrorCode.VALIDATION_ERROR, "Request validation failed", extractRequest(request), errors);
        return handleExceptionInternal(ex, problem, headers, ErrorCode.VALIDATION_ERROR.getStatus(), request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        ProblemDetail problem = problemDetailFactory.create(
                ErrorCode.BAD_REQUEST, "Malformed or unreadable JSON request body", extractRequest(request));
        return handleExceptionInternal(ex, problem, headers, ErrorCode.BAD_REQUEST.getStatus(), request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        List<FieldValidationError> errors = ex.getParameterValidationResults().stream()
                .flatMap(res -> res.getResolvableErrors().stream()
                        .map(err -> new FieldValidationError(
                                res.getMethodParameter().getParameterName() != null
                                        ? res.getMethodParameter().getParameterName()
                                        : "parameter",
                                err.getDefaultMessage() != null ? err.getDefaultMessage() : "Invalid value")))
                .sorted(Comparator.comparing(FieldValidationError::field).thenComparing(FieldValidationError::message))
                .toList();
        ProblemDetail problem = problemDetailFactory.create(
                ErrorCode.VALIDATION_ERROR, "Request validation failed", extractRequest(request), errors);
        return handleExceptionInternal(ex, problem, headers, ErrorCode.VALIDATION_ERROR.getStatus(), request);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(
            MissingServletRequestParameterException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        List<FieldValidationError> errors = List.of(new FieldValidationError(
                ex.getParameterName(), "Required parameter '" + ex.getParameterName() + "' is missing"));
        ProblemDetail problem = problemDetailFactory.create(
                ErrorCode.VALIDATION_ERROR, ex.getMessage(), extractRequest(request), errors);
        return handleExceptionInternal(ex, problem, headers, ErrorCode.VALIDATION_ERROR.getStatus(), request);
    }

    @Override
    protected ResponseEntity<Object> handleNoHandlerFoundException(
            NoHandlerFoundException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        ProblemDetail problem = problemDetailFactory.create(
                ErrorCode.RESOURCE_NOT_FOUND, "Endpoint not found: " + ex.getRequestURL(), extractRequest(request));
        return handleExceptionInternal(ex, problem, headers, ErrorCode.RESOURCE_NOT_FOUND.getStatus(), request);
    }

    private HttpServletRequest extractRequest(WebRequest webRequest) {
        if (webRequest instanceof ServletWebRequest servletWebRequest) {
            return servletWebRequest.getRequest();
        }
        return null;
    }
}

