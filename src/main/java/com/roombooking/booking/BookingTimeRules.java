package com.roombooking.booking;

import com.roombooking.common.ApiError.FieldError;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * The time rules every booking must meet. Pure, so it is unit-tested without Spring. Returns one
 * entry per broken rule (field "start" or "end"), so a 400 can name every invalid field at once.
 */
public final class BookingTimeRules {

    public static final LocalTime OPENS = LocalTime.of(9, 0);
    public static final LocalTime CLOSES = LocalTime.of(18, 0);
    public static final int STEP_MINUTES = 15;
    public static final Duration MAX_LENGTH = Duration.ofHours(4);

    private BookingTimeRules() {
    }

    public static List<FieldError> check(LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        List<FieldError> errors = new ArrayList<>();
        if (!onStep(start)) {
            errors.add(new FieldError("start", "must be on a 15-minute step (e.g. 10:00, 10:15)"));
        }
        if (!onStep(end)) {
            errors.add(new FieldError("end", "must be on a 15-minute step (e.g. 10:00, 10:15)"));
        }
        if (start.isBefore(now)) {
            errors.add(new FieldError("start", "must not be in the past"));
        }
        if (!end.isAfter(start)) {
            errors.add(new FieldError("end", "must be after start"));
            return errors; // the remaining rules assume start < end
        }
        if (!end.toLocalDate().equals(start.toLocalDate())) {
            errors.add(new FieldError("end", "must be on the same day as start"));
        } else {
            if (start.toLocalTime().isBefore(OPENS)) {
                errors.add(new FieldError("start", "must be within working hours 09:00–18:00"));
            }
            if (end.toLocalTime().isAfter(CLOSES)) {
                errors.add(new FieldError("end", "must be within working hours 09:00–18:00"));
            }
        }
        if (Duration.between(start, end).compareTo(MAX_LENGTH) > 0) {
            errors.add(new FieldError("end", "booking can last at most 4 hours"));
        }
        return errors;
    }

    private static boolean onStep(LocalDateTime t) {
        return t.getMinute() % STEP_MINUTES == 0 && t.getSecond() == 0 && t.getNano() == 0;
    }
}
