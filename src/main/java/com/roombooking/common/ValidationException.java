package com.roombooking.common;

import java.util.List;

/** A business-rule violation on request fields (e.g. outside working hours): mapped to 400. */
public class ValidationException extends RuntimeException {

    private final List<ApiError.FieldError> fieldErrors;

    public ValidationException(List<ApiError.FieldError> fieldErrors) {
        super("Validation failed");
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    public static ValidationException of(String field, String message) {
        return new ValidationException(List.of(new ApiError.FieldError(field, message)));
    }

    public List<ApiError.FieldError> getFieldErrors() {
        return fieldErrors;
    }
}
