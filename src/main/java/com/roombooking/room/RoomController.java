package com.roombooking.room;

import com.roombooking.booking.BookingResponse;
import com.roombooking.booking.BookingService;
import com.roombooking.common.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Rooms", description = "Meeting rooms and their bookings")
@RestController
@RequestMapping("/api/rooms")
public class RoomController {

    private final RoomRepository rooms;
    private final BookingService bookings;

    public RoomController(RoomRepository rooms, BookingService bookings) {
        this.rooms = rooms;
        this.bookings = bookings;
    }

    @Operation(summary = "List all rooms", description = "Seeded on startup; includes inactive rooms.")
    @ApiResponse(responseCode = "200", description = "Rooms sorted by name")
    @GetMapping
    @Transactional(readOnly = true)
    public List<RoomResponse> list() {
        return rooms.findAllByOrderByNameAsc().stream().map(RoomResponse::from).toList();
    }

    @Operation(summary = "List a room's bookings for a date",
            description = "Active (not cancelled) bookings starting on the date, in time order. Not paged: "
                    + "one room-day holds at most 36 bookings.")
    @ApiResponse(responseCode = "200", description = "Bookings in time order")
    @ApiResponse(responseCode = "400", description = "Missing or malformed date, or a non-numeric room id",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Unknown room",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @GetMapping("/{roomId}/bookings")
    public List<BookingResponse> bookingsOnDate(
            @Parameter(description = "Room id", example = "1") @PathVariable Long roomId,
            @Parameter(description = "Date (ISO yyyy-MM-dd)", example = "2026-12-22")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return bookings.listForRoom(roomId, date);
    }
}
