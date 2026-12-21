package com.roombooking.booking;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "A new booking. Times are office wall-clock times (ISO-8601, no offset).")
public record CreateBookingRequest(
        @Schema(description = "Id of an active room (see GET /api/rooms)", example = "1")
        @NotNull @Positive
        Long roomId,

        @Schema(example = "Sprint planning", maxLength = 200)
        @NotBlank @Size(max = 200)
        String title,

        @Schema(description = "Always added to the attendees", example = "asha@example.com")
        @NotBlank @Email @Size(max = 254)
        String organiserEmail,

        @Schema(description = "Other attendees; duplicates and the organiser are merged. "
                + "Total attendees (with the organiser) must not exceed the room's capacity.",
                example = "[\"ravi@example.com\", \"meera@example.com\"]")
        @Size(max = 100)
        List<@NotBlank @Email @Size(max = 254) String> attendees,

        @Schema(description = "Same day as end, 09:00–18:00, on a 15-minute step, not in the past",
                example = "2026-12-22T10:00:00")
        @NotNull
        LocalDateTime start,

        @Schema(description = "After start, same day, by 18:00, on a 15-minute step, at most 4 hours after start",
                example = "2026-12-22T11:00:00")
        @NotNull
        LocalDateTime end) {
}
