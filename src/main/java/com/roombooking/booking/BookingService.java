package com.roombooking.booking;

import com.roombooking.common.ApiError.FieldError;
import com.roombooking.common.ConflictException;
import com.roombooking.common.NotFoundException;
import com.roombooking.common.ValidationException;
import com.roombooking.room.Room;
import com.roombooking.room.RoomRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingService {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final BookingRepository bookings;
    private final RoomRepository rooms;
    private final Clock clock;

    public BookingService(BookingRepository bookings, RoomRepository rooms, Clock clock) {
        this.bookings = bookings;
        this.rooms = rooms;
        this.clock = clock;
    }

    /**
     * Checks run cheapest first: time rules (400), then the room (404, inactive 400), then capacity
     * (400), then the overlap (409). The room row is locked for the rest of the transaction, so check
     * and insert are atomic per room: of N simultaneous overlapping requests exactly one succeeds.
     */
    @Transactional
    public BookingResponse create(CreateBookingRequest req) {
        List<FieldError> errors = new ArrayList<>(
                BookingTimeRules.check(req.start(), req.end(), LocalDateTime.now(clock)));
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }

        // Row lock on the room: concurrent creates for the same room queue here, so the overlap check
        // below always sees bookings committed by the request before it (works across app instances).
        Room room = rooms.findByIdForUpdate(req.roomId())
                .orElseThrow(() -> new NotFoundException("Room " + req.roomId() + " not found"));
        if (!room.isActive()) {
            throw ValidationException.of("roomId", "room '" + room.getName() + "' is not active");
        }

        String organiser = normalise(req.organiserEmail());
        Set<String> attendees = new LinkedHashSet<>();
        attendees.add(organiser);
        if (req.attendees() != null) {
            req.attendees().stream().map(BookingService::normalise).forEach(attendees::add);
        }
        if (attendees.size() > room.getCapacity()) {
            throw ValidationException.of("attendees", attendees.size() + " attendees (including the organiser) "
                    + "exceed room '" + room.getName() + "' capacity of " + room.getCapacity());
        }

        bookings.findClashes(room.getId(), req.start(), req.end(), Limit.of(1)).stream().findFirst()
                .ifPresent(clash -> {
                    throw new ConflictException("Room '" + room.getName() + "' is already booked "
                            + HH_MM.format(clash.getStartTime()) + "–" + HH_MM.format(clash.getEndTime())
                            + " by booking " + clash.getId() + " ('" + clash.getTitle() + "')");
                });

        Booking saved = bookings.save(new Booking(room, req.title().trim(), organiser, attendees,
                req.start(), req.end(), Instant.now(clock)));
        return BookingResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public BookingResponse get(Long id) {
        return BookingResponse.from(find(id));
    }

    /** The room's active bookings that start on the date, in time order. */
    @Transactional(readOnly = true)
    public List<BookingResponse> listForRoom(Long roomId, LocalDate date) {
        if (!rooms.existsById(roomId)) {
            throw new NotFoundException("Room " + roomId + " not found");
        }
        return bookings.findActiveForRoomOnDay(roomId, date.atStartOfDay(), date.plusDays(1).atStartOfDay())
                .stream().map(BookingResponse::from).toList();
    }

    /** Cancelling frees the room. Cancelling an already cancelled booking is a no-op. */
    @Transactional
    public void cancel(Long id) {
        find(id).cancel();
    }

    private Booking find(Long id) {
        return bookings.findDetailedById(id)
                .orElseThrow(() -> new NotFoundException("Booking " + id + " not found"));
    }

    private static String normalise(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
