package com.roombooking.booking;

import com.roombooking.common.ApiError.FieldError;
import com.roombooking.common.ConflictException;
import com.roombooking.common.NotFoundException;
import com.roombooking.common.ValidationException;
import com.roombooking.room.Room;
import com.roombooking.room.RoomRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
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

    /** The created booking, and whether it was replayed for a retried Idempotency-Key. */
    public record CreateResult(BookingResponse booking, boolean replayed) {
    }

    /**
     * Checks run cheapest first: time rules (400), then the room (404, inactive 400), then capacity
     * (400), then the overlap (409). The room row is locked for the rest of the transaction, so check
     * and insert are atomic per room: of N simultaneous overlapping requests exactly one succeeds.
     *
     * <p>Retries: with an {@code idempotencyKey}, a request whose key already created a booking returns
     * that booking instead of creating another. The key is checked before the time rules (a retry still
     * replays after its start time has passed) and again under the room lock (simultaneous retries queue
     * on the lock, so only the first inserts). The UNIQUE column is the last line of defence.
     */
    @Transactional
    public CreateResult create(CreateBookingRequest req, String idempotencyKey) {
        String organiser = normalise(req.organiserEmail());
        Set<String> attendees = new LinkedHashSet<>();
        attendees.add(organiser);
        if (req.attendees() != null) {
            req.attendees().stream().map(BookingService::normalise).forEach(attendees::add);
        }
        String requestHash = idempotencyKey == null ? null : requestHash(req, organiser, attendees);

        Optional<CreateResult> replay = replay(idempotencyKey, requestHash);
        if (replay.isPresent()) {
            return replay.get();
        }

        List<FieldError> errors = new ArrayList<>(
                BookingTimeRules.check(req.start(), req.end(), LocalDateTime.now(clock)));
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }

        // Row lock on the room: concurrent creates for the same room queue here, so the overlap check
        // below always sees bookings committed by the request before it (works across app instances).
        Room room = rooms.findByIdForUpdate(req.roomId())
                .orElseThrow(() -> new NotFoundException("Room " + req.roomId() + " not found"));
        replay = replay(idempotencyKey, requestHash);
        if (replay.isPresent()) {
            return replay.get();
        }
        if (!room.isActive()) {
            throw ValidationException.of("roomId", "room '" + room.getName() + "' is not active");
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

        Booking saved = bookings.saveAndFlush(new Booking(room, req.title().trim(), organiser, attendees,
                req.start(), req.end(), Instant.now(clock), idempotencyKey, requestHash));
        return new CreateResult(BookingResponse.from(saved), false);
    }

    private Optional<CreateResult> replay(String idempotencyKey, String requestHash) {
        if (idempotencyKey == null) {
            return Optional.empty();
        }
        return bookings.findByIdempotencyKey(idempotencyKey).map(existing -> {
            if (!existing.getRequestHash().equals(requestHash)) {
                throw new ConflictException("Idempotency-Key '" + idempotencyKey + "' was already used by booking "
                        + existing.getId() + " with a different request");
            }
            return new CreateResult(BookingResponse.from(existing), true);
        });
    }

    /** SHA-256 over the normalised request, so a retry matches even if email case or order differs. */
    private static String requestHash(CreateBookingRequest req, String organiser, Set<String> attendees) {
        String canonical = String.join("|", String.valueOf(req.roomId()), req.title().trim(), organiser,
                String.join(",", new TreeSet<>(attendees)), String.valueOf(req.start()), String.valueOf(req.end()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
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
