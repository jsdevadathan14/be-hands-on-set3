package com.roombooking.availability;

import com.roombooking.room.RoomResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "A time when every requested attendee is free, and the rooms that can host them")
public record FreeSlotResponse(
        @Schema(example = "2026-12-22T11:00:00") LocalDateTime start,
        @Schema(example = "2026-12-22T13:00:00") LocalDateTime end,
        @Schema(description = "Active rooms free for the whole slot with capacity for the group, smallest first. "
                + "Empty if no room fits.")
        List<RoomResponse> rooms) {
}
