package com.roombooking.booking;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "A booking")
public record BookingResponse(
        @Schema(example = "12") Long id,
        @Schema(example = "1") Long roomId,
        @Schema(example = "Orion") String roomName,
        @Schema(example = "Sprint planning") String title,
        @Schema(example = "asha@example.com") String organiserEmail,
        @Schema(description = "Lower-cased, sorted; always includes the organiser",
                example = "[\"asha@example.com\", \"ravi@example.com\"]")
        List<String> attendees,
        @Schema(example = "2026-12-22T10:00:00") LocalDateTime start,
        @Schema(example = "2026-12-22T11:00:00") LocalDateTime end,
        @Schema(example = "ACTIVE") BookingStatus status,
        @Schema(example = "2026-12-21T04:30:00Z") Instant createdAt) {

    static BookingResponse from(Booking b) {
        return new BookingResponse(b.getId(), b.getRoom().getId(), b.getRoom().getName(), b.getTitle(),
                b.getOrganiserEmail(), b.getAttendees().stream().sorted().toList(), b.getStartTime(),
                b.getEndTime(), b.getStatus(), b.getCreatedAt());
    }
}
