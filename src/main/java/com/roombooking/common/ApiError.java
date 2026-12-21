package com.roombooking.common;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** The one JSON shape every error response uses. */
@Schema(description = "Error response used by every endpoint for 4xx and 5xx")
public record ApiError(
        @Schema(example = "2026-12-21T10:15:30Z") Instant timestamp,
        @Schema(example = "409") int status,
        @Schema(example = "Conflict") String error,
        @Schema(example = "Room 'Orion' is already booked 10:00–11:00 by booking 12") String message,
        @Schema(example = "/api/bookings") String path,
        @Schema(description = "One entry per invalid field; empty when the error is not a validation error")
        List<FieldError> fieldErrors) {

    public record FieldError(
            @Schema(example = "end") String field,
            @Schema(example = "must be after start") String message) {
    }
}
