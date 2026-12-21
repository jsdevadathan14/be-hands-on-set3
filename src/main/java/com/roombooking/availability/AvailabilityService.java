package com.roombooking.availability;

import com.roombooking.availability.FreeSlotFinder.Interval;
import com.roombooking.booking.Booking;
import com.roombooking.booking.BookingRepository;
import com.roombooking.booking.BookingTimeRules;
import com.roombooking.common.ValidationException;
import com.roombooking.room.Room;
import com.roombooking.room.RoomRepository;
import com.roombooking.room.RoomResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AvailabilityService {

    private final BookingRepository bookings;
    private final RoomRepository rooms;
    private final Clock clock;

    public AvailabilityService(BookingRepository bookings, RoomRepository rooms, Clock clock) {
        this.bookings = bookings;
        this.rooms = rooms;
        this.clock = clock;
    }

    /**
     * Every slot in working hours of at least {@code minutes} when all attendees are free, in time order,
     * with the active rooms that are free for the whole slot and big enough for the group. Reads only
     * ACTIVE bookings, so cancelled ones never block, and the sweep is order-independent.
     */
    @Transactional(readOnly = true)
    public List<FreeSlotResponse> freeSlots(LocalDate date, int minutes, Collection<String> attendeeEmails) {
        Set<String> attendees = attendeeEmails.stream()
                .map(e -> e.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toCollection(TreeSet::new));

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        if (date.isBefore(today)) {
            throw ValidationException.of("date", "must not be in the past");
        }
        LocalDateTime from = date.atTime(BookingTimeRules.OPENS);
        LocalDateTime to = date.atTime(BookingTimeRules.CLOSES);
        if (date.equals(today)) {
            LocalDateTime nextStep = roundUpToStep(now);
            if (nextStep.isAfter(from)) {
                from = nextStep; // slots that have already started can't be booked
            }
        }

        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime nextDayStart = date.plusDays(1).atStartOfDay();
        List<Interval> busy = bookings.findActiveForAnyAttendeeOnDay(attendees, dayStart, nextDayStart).stream()
                .map(b -> new Interval(b.getStartTime(), b.getEndTime()))
                .toList();
        List<Interval> slots = FreeSlotFinder.find(busy, from, to, Duration.ofMinutes(minutes));
        if (slots.isEmpty()) {
            return List.of();
        }

        List<Room> bigEnough = rooms.findByActiveTrueAndCapacityGreaterThanEqualOrderByCapacityAscNameAsc(attendees.size());
        Map<Long, List<Booking>> bookingsByRoom = bookings.findActiveOnDay(dayStart, nextDayStart).stream()
                .collect(Collectors.groupingBy(b -> b.getRoom().getId()));

        return slots.stream()
                .map(slot -> new FreeSlotResponse(slot.start(), slot.end(), bigEnough.stream()
                        .filter(room -> isFree(bookingsByRoom.getOrDefault(room.getId(), List.of()), slot))
                        .map(RoomResponse::from)
                        .toList()))
                .toList();
    }

    private static boolean isFree(List<Booking> roomBookings, Interval slot) {
        return roomBookings.stream().noneMatch(b ->
                b.getStartTime().isBefore(slot.end()) && b.getEndTime().isAfter(slot.start()));
    }

    private static LocalDateTime roundUpToStep(LocalDateTime t) {
        LocalDateTime minute = t.truncatedTo(ChronoUnit.MINUTES);
        if (minute.isBefore(t)) {
            minute = minute.plusMinutes(1);
        }
        int remainder = minute.getMinute() % BookingTimeRules.STEP_MINUTES;
        return remainder == 0 ? minute : minute.plusMinutes(BookingTimeRules.STEP_MINUTES - remainder);
    }
}
