package com.roombooking.room;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "A meeting room")
public record RoomResponse(
        @Schema(example = "1") Long id,
        @Schema(example = "Orion") String name,
        @Schema(description = "Maximum attendees, organiser included", example = "4") int capacity,
        @Schema(description = "Only active rooms can be booked", example = "true") boolean active) {

    public static RoomResponse from(Room room) {
        return new RoomResponse(room.getId(), room.getName(), room.getCapacity(), room.isActive());
    }
}
