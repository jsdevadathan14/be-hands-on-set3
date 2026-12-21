package com.roombooking.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Turns every error into the one {@link ApiError} JSON shape. It only handles exceptions, so it leaves
 * successful springdoc responses (/v3/api-docs, /swagger-ui) alone. ApiDocsTest guards that.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final Comparator<ApiError.FieldError> BY_FIELD =
            Comparator.comparing(ApiError.FieldError::field).thenComparing(ApiError.FieldError::message);

    private final Clock clock;

    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> bodyValidation(MethodArgumentNotValidException ex, HttpServletRequest req) {
        List<ApiError.FieldError> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new ApiError.FieldError(e.getField(), e.getDefaultMessage()))
                .sorted(BY_FIELD).toList();
        return validationFailed(errors, req);
    }

    /**
     * Method validation (constraints on @RequestParam / @RequestHeader). When a method has such
     * constraints, Spring may also validate its @Valid @RequestBody here, so a body's errors
     * ({@link ParameterErrors}) keep their own field names ("title"), not the parameter's ("request").
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ApiError> parameterValidation(HandlerMethodValidationException ex, HttpServletRequest req) {
        List<ApiError.FieldError> errors = ex.getParameterValidationResults().stream()
                .flatMap(r -> r instanceof ParameterErrors bodyErrors
                        ? bodyErrors.getFieldErrors().stream()
                                .map(e -> new ApiError.FieldError(e.getField(), e.getDefaultMessage()))
                        : r.getResolvableErrors().stream().map(e -> new ApiError.FieldError(
                                r.getMethodParameter().getParameterName(), e.getDefaultMessage())))
                .sorted(BY_FIELD).toList();
        return validationFailed(errors, req);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiError> constraintViolation(ConstraintViolationException ex, HttpServletRequest req) {
        List<ApiError.FieldError> errors = ex.getConstraintViolations().stream()
                .map(v -> new ApiError.FieldError(lastNode(v.getPropertyPath().toString()), v.getMessage()))
                .sorted(BY_FIELD).toList();
        return validationFailed(errors, req);
    }

    @ExceptionHandler(ValidationException.class)
    ResponseEntity<ApiError> businessValidation(ValidationException ex, HttpServletRequest req) {
        return validationFailed(ex.getFieldErrors(), req);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiError> typeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest req) {
        String expected = ex.getRequiredType() == null ? "a valid value" : ex.getRequiredType().getSimpleName();
        return validationFailed(List.of(new ApiError.FieldError(ex.getName(), "must be " + expected)), req);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ApiError> missingParameter(MissingServletRequestParameterException ex, HttpServletRequest req) {
        return validationFailed(List.of(new ApiError.FieldError(ex.getParameterName(), "is required")), req);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ApiError> missingHeader(MissingRequestHeaderException ex, HttpServletRequest req) {
        return validationFailed(List.of(new ApiError.FieldError(ex.getHeaderName(), "header is required")), req);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiError> unreadableBody(HttpMessageNotReadableException ex, HttpServletRequest req) {
        return build(HttpStatus.BAD_REQUEST, "Request body is missing or malformed JSON", List.of(), req);
    }

    @ExceptionHandler({NotFoundException.class, NoResourceFoundException.class})
    ResponseEntity<ApiError> notFound(Exception ex, HttpServletRequest req) {
        String message = ex instanceof NotFoundException ? ex.getMessage() : "No endpoint " + req.getRequestURI();
        return build(HttpStatus.NOT_FOUND, message, List.of(), req);
    }

    @ExceptionHandler(ConflictException.class)
    ResponseEntity<ApiError> conflict(ConflictException ex, HttpServletRequest req) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), List.of(), req);
    }

    /** Lock wait timed out or a unique constraint (e.g. Idempotency-Key) raced: a conflict, not a 500. */
    @ExceptionHandler({PessimisticLockingFailureException.class, DataIntegrityViolationException.class})
    ResponseEntity<ApiError> concurrentConflict(Exception ex, HttpServletRequest req) {
        log.info("Concurrent write conflict on {}: {}", req.getRequestURI(), ex.getMessage());
        String message = ex instanceof PessimisticLockingFailureException
                ? "The room is busy with another booking request; please retry"
                : "The request conflicts with data written at the same time; please retry";
        return build(HttpStatus.CONFLICT, message, List.of(), req);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> methodNotAllowed(HttpRequestMethodNotSupportedException ex, HttpServletRequest req) {
        return build(HttpStatus.METHOD_NOT_ALLOWED, ex.getMessage(), List.of(), req);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiError> unsupportedMediaType(HttpMediaTypeNotSupportedException ex, HttpServletRequest req) {
        return build(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ex.getMessage(), List.of(), req);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception ex, HttpServletRequest req) {
        log.error("Unhandled error on {} {}", req.getMethod(), req.getRequestURI(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", List.of(), req);
    }

    private ResponseEntity<ApiError> validationFailed(List<ApiError.FieldError> errors, HttpServletRequest req) {
        return build(HttpStatus.BAD_REQUEST, "Validation failed", errors, req);
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String message, List<ApiError.FieldError> errors,
                                           HttpServletRequest req) {
        ApiError body = new ApiError(Instant.now(clock), status.value(), status.getReasonPhrase(), message,
                req.getRequestURI(), errors);
        return ResponseEntity.status(status).body(body);
    }

    private static String lastNode(String propertyPath) {
        int dot = propertyPath.lastIndexOf('.');
        return dot < 0 ? propertyPath : propertyPath.substring(dot + 1);
    }
}
