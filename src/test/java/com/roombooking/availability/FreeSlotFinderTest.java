package com.roombooking.availability;

import static org.assertj.core.api.Assertions.assertThat;

import com.roombooking.availability.FreeSlotFinder.Interval;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class FreeSlotFinderTest {

    private static final String DAY = "2026-12-22T";
    private static final LocalDateTime OPEN = t("09:00");
    private static final LocalDateTime CLOSE = t("18:00");

    private static LocalDateTime t(String hhmm) {
        return LocalDateTime.parse(DAY + hhmm);
    }

    private static Interval i(String start, String end) {
        return new Interval(t(start), t(end));
    }

    private static List<Interval> find(List<Interval> busy, int minutes) {
        return FreeSlotFinder.find(busy, OPEN, CLOSE, Duration.ofMinutes(minutes));
    }

    @Test
    @DisplayName("Q2-AC1: A (10–11, 09:30–10:30) and B (13–14, 13:15–13:45), D=30 → 09:00–09:30, 11:00–13:00, 14:00–18:00")
    void acceptanceExample() {
        List<Interval> busy = List.of(i("10:00", "11:00"), i("09:30", "10:30"), i("13:00", "14:00"), i("13:15", "13:45"));

        assertThat(find(busy, 30)).containsExactly(i("09:00", "09:30"), i("11:00", "13:00"), i("14:00", "18:00"));
    }

    @Test
    @DisplayName("The result does not depend on the order bookings were created in")
    void orderIndependent() {
        List<Interval> busy = new ArrayList<>(List.of(i("13:15", "13:45"), i("10:00", "11:00"), i("13:00", "14:00"), i("09:30", "10:30")));
        List<Interval> expected = find(busy, 30);
        Collections.reverse(busy);
        assertThat(find(busy, 30)).isEqualTo(expected);
    }

    @Test
    @DisplayName("Gaps shorter than D are dropped; a gap of exactly D is kept")
    void minimumDuration() {
        List<Interval> busy = List.of(i("09:15", "10:00"), i("10:30", "17:45"));

        assertThat(find(busy, 30)).containsExactly(i("10:00", "10:30"));
        assertThat(find(busy, 15)).containsExactly(i("09:00", "09:15"), i("10:00", "10:30"), i("17:45", "18:00"));
    }

    @Test
    @DisplayName("No bookings: the whole working day is free; a fully booked day has no slots")
    void emptyAndFull() {
        assertThat(find(List.of(), 60)).containsExactly(i("09:00", "18:00"));
        assertThat(find(List.of(i("09:00", "13:00"), i("12:00", "18:00")), 15)).isEmpty();
    }

    @Test
    @DisplayName("Back-to-back bookings leave no gap; a nested booking doesn't shrink the busy block")
    void backToBackAndNested() {
        assertThat(find(List.of(i("09:00", "10:00"), i("10:00", "11:00"), i("10:15", "10:30")), 30))
                .containsExactly(i("11:00", "18:00"));
    }

    @Test
    @DisplayName("A window starting later (e.g. today, after now) only returns slots from then on")
    void laterWindowStart() {
        assertThat(FreeSlotFinder.find(List.of(i("09:00", "12:00")), t("11:00"), CLOSE, Duration.ofMinutes(30)))
                .containsExactly(i("12:00", "18:00"));
        assertThat(FreeSlotFinder.find(List.of(), CLOSE, CLOSE, Duration.ofMinutes(15))).isEmpty();
    }
}
