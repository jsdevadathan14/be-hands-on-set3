package com.roombooking.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.roombooking.common.ApiError.FieldError;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BookingTimeRulesTest {

    private static final LocalDateTime NOW = LocalDateTime.parse("2026-12-21T08:00");

    private static List<FieldError> check(String start, String end) {
        return BookingTimeRules.check(LocalDateTime.parse(start), LocalDateTime.parse(end), NOW);
    }

    @ParameterizedTest(name = "{0} – {1} is valid")
    @CsvSource({
            "2026-12-22T09:00, 2026-12-22T10:00",   // opening time
            "2026-12-22T17:45, 2026-12-22T18:00",   // closing time, 15 minutes
            "2026-12-22T10:00, 2026-12-22T14:00",   // exactly 4 hours
            "2026-12-22T13:15, 2026-12-22T13:30"    // shortest booking, 15 minutes
    })
    void valid(String start, String end) {
        assertThat(check(start, end)).isEmpty();
    }

    @Test
    @DisplayName("Start before 09:00 is outside working hours")
    void startBeforeOpening() {
        assertThat(check("2026-12-22T08:45", "2026-12-22T09:30"))
                .containsExactly(new FieldError("start", "must be within working hours 09:00–18:00"));
    }

    @Test
    @DisplayName("End after 18:00 is outside working hours")
    void endAfterClosing() {
        assertThat(check("2026-12-22T17:00", "2026-12-22T18:15"))
                .containsExactly(new FieldError("end", "must be within working hours 09:00–18:00"));
    }

    @Test
    @DisplayName("Times off the 15-minute grid are rejected per field")
    void offGrid() {
        assertThat(check("2026-12-22T10:10", "2026-12-22T11:05")).containsExactlyInAnyOrder(
                new FieldError("start", "must be on a 15-minute step (e.g. 10:00, 10:15)"),
                new FieldError("end", "must be on a 15-minute step (e.g. 10:00, 10:15)"));
    }

    @Test
    @DisplayName("Seconds also break the 15-minute step")
    void secondsOffGrid() {
        assertThat(check("2026-12-22T10:00:30", "2026-12-22T11:00"))
                .containsExactly(new FieldError("start", "must be on a 15-minute step (e.g. 10:00, 10:15)"));
    }

    @Test
    @DisplayName("Start must be before end; equal times are rejected")
    void startBeforeEnd() {
        assertThat(check("2026-12-22T11:00", "2026-12-22T10:00"))
                .containsExactly(new FieldError("end", "must be after start"));
        assertThat(check("2026-12-22T11:00", "2026-12-22T11:00"))
                .containsExactly(new FieldError("end", "must be after start"));
    }

    @Test
    @DisplayName("Longer than 4 hours is rejected")
    void tooLong() {
        assertThat(check("2026-12-22T09:00", "2026-12-22T13:15"))
                .containsExactly(new FieldError("end", "booking can last at most 4 hours"));
    }

    @Test
    @DisplayName("A booking spanning two days is rejected")
    void spansTwoDays() {
        assertThat(check("2026-12-22T17:00", "2026-12-23T09:00")).contains(
                new FieldError("end", "must be on the same day as start"));
    }

    @Test
    @DisplayName("A start in the past is rejected")
    void inThePast() {
        assertThat(BookingTimeRules.check(LocalDateTime.parse("2026-12-21T10:00"),
                LocalDateTime.parse("2026-12-21T11:00"), LocalDateTime.parse("2026-12-21T10:30")))
                .containsExactly(new FieldError("start", "must not be in the past"));
    }
}
