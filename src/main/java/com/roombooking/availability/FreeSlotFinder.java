package com.roombooking.availability;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Finds the gaps between busy intervals. Pure, so it is unit-tested without Spring.
 *
 * <p>Sort the busy intervals by start, then sweep a cursor from the window start. A gap of at least
 * {@code min} before the next busy interval is a free slot. The cursor then jumps to the furthest busy
 * end seen so far, so overlapping and nested busy intervals (one person's bookings can overlap) merge
 * naturally. Input order doesn't matter. O(n log n).
 */
public final class FreeSlotFinder {

    /** A half-open interval [start, end). */
    public record Interval(LocalDateTime start, LocalDateTime end) {
    }

    private FreeSlotFinder() {
    }

    public static List<Interval> find(List<Interval> busy, LocalDateTime from, LocalDateTime to, Duration min) {
        List<Interval> free = new ArrayList<>();
        if (!from.isBefore(to)) {
            return free;
        }
        List<Interval> sorted = busy.stream().sorted(Comparator.comparing(Interval::start)).toList();
        LocalDateTime cursor = from;
        for (Interval b : sorted) {
            if (!b.start().isBefore(to)) {
                break; // starts at or after the window ends
            }
            if (b.start().isAfter(cursor)) {
                addIfLongEnough(free, cursor, b.start(), min);
            }
            if (b.end().isAfter(cursor)) {
                cursor = b.end();
            }
        }
        addIfLongEnough(free, cursor, to, min);
        return free;
    }

    private static void addIfLongEnough(List<Interval> free, LocalDateTime start, LocalDateTime end, Duration min) {
        if (start.isBefore(end) && Duration.between(start, end).compareTo(min) >= 0) {
            free.add(new Interval(start, end));
        }
    }
}
