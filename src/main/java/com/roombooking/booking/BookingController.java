package com.roombooking.booking;

import com.roombooking.common.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Bookings", description = "Create, read and cancel room bookings")
@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final BookingService service;

    public BookingController(BookingService service) {
        this.service = service;
    }

    @Operation(summary = "Create a booking",
            description = "Single day, 09:00–18:00, 15-minute steps, at most 4 hours, not in the past, "
                    + "attendees within the room's capacity, and no overlap with another active booking "
                    + "in the same room (back-to-back is allowed). Safe under simultaneous requests: of "
                    + "several overlapping requests exactly one succeeds. Send an Idempotency-Key to retry "
                    + "safely: a retry with the same key returns the original booking (header "
                    + "Idempotent-Replayed: true) and never creates a second one.")
    @ApiResponse(responseCode = "201", description = "Booking created, or replayed for a retried Idempotency-Key",
            headers = @Header(name = REPLAYED_HEADER, description = "true when the booking was replayed for a retry",
                    schema = @Schema(type = "boolean")))
    @ApiResponse(responseCode = "400", description = "Invalid input, one entry per invalid field",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Unknown room",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "Overlaps an existing booking (the message names it), "
            + "the room was busy with a simultaneous request, or the Idempotency-Key was used for a different request",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PostMapping
    public ResponseEntity<BookingResponse> create(
            @Parameter(description = "Client-generated key (e.g. a UUID) identifying this booking request; "
                    + "reuse it on retries. 1–100 characters, optional.", example = "7f1c2a9e-booking-1")
            @RequestHeader(name = "Idempotency-Key", required = false) @Size(min = 1, max = 100) String idempotencyKey,
            @Valid @RequestBody CreateBookingRequest request) {
        BookingService.CreateResult result = service.create(request, idempotencyKey);
        BookingResponse booking = result.booking();
        ResponseEntity.BodyBuilder response = ResponseEntity.created(URI.create("/api/bookings/" + booking.id()));
        if (result.replayed()) {
            response.header(REPLAYED_HEADER, "true");
        }
        return response.body(booking);
    }

    @Operation(summary = "Get one booking")
    @ApiResponse(responseCode = "200", description = "The booking")
    @ApiResponse(responseCode = "400", description = "The id is not a number",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Unknown booking",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @GetMapping("/{id}")
    public BookingResponse get(@Parameter(description = "Booking id", example = "1") @PathVariable Long id) {
        return service.get(id);
    }

    @Operation(summary = "Cancel a booking",
            description = "The booking is kept with status CANCELLED and no longer blocks the room. "
                    + "Cancelling twice is allowed.")
    @ApiResponse(responseCode = "204", description = "Cancelled")
    @ApiResponse(responseCode = "400", description = "The id is not a number",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Unknown booking",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> cancel(@Parameter(description = "Booking id", example = "1") @PathVariable Long id) {
        service.cancel(id);
        return ResponseEntity.noContent().build();
    }
}
