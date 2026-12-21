package com.roombooking.availability;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.roombooking.booking.BookingRepository;
import com.roombooking.room.RoomRepository;
import com.roombooking.support.FixedClockConfig;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(FixedClockConfig.class)
class AvailabilityApiTest {

    private static final String DAY = "2026-12-22"; // the clock is pinned to 2026-12-21 08:00
    private static final String A = "a@example.com";
    private static final String B = "b@example.com";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired BookingRepository bookings;
    @Autowired RoomRepository rooms;

    @BeforeEach
    void cleanBookings() {
        bookings.deleteAll();
    }

    @Test
    @DisplayName("Q2-AC1: A (10–11, 09:30–10:30), B (13–14, 13:15–13:45), D=30 → exactly 09:00–09:30, 11:00–13:00, 14:00–18:00")
    void acceptanceExample() throws Exception {
        // One person's bookings may overlap, so they are in different rooms; created out of time order.
        book("Lyra", B, "13:00", "14:00");
        book("Orion", A, "10:00", "11:00");
        book("Andromeda", B, "13:15", "13:45");
        book("Vega", A, "09:30", "10:30");

        freeSlots(30, A, B)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].start").value(DAY + "T09:00:00"))
                .andExpect(jsonPath("$[0].end").value(DAY + "T09:30:00"))
                .andExpect(jsonPath("$[1].start").value(DAY + "T11:00:00"))
                .andExpect(jsonPath("$[1].end").value(DAY + "T13:00:00"))
                .andExpect(jsonPath("$[2].start").value(DAY + "T14:00:00"))
                .andExpect(jsonPath("$[2].end").value(DAY + "T18:00:00"));
    }

    @Test
    @DisplayName("Rooms per slot: active, free for the whole slot, big enough for the group, smallest first")
    void roomsForEachSlot() throws Exception {
        book("Orion", A, "10:00", "11:00");
        book("Vega", "x@example.com", "12:00", "13:00"); // x is not in the group, so only the room is busy

        // A and B are free 09:00–10:00 and 11:00–18:00.
        freeSlots(60, A, B)
                .andExpect(jsonPath("$", hasSize(2)))
                // 09:00–10:00: every active room is free; smallest fitting room first.
                .andExpect(jsonPath("$[0].rooms[*].name", contains("Orion", "Vega", "Lyra", "Andromeda", "Phoenix")))
                // 11:00–18:00: Orion's booking ended at 11:00 (back-to-back is free); Vega is busy 12–13.
                .andExpect(jsonPath("$[1].rooms[*].name", contains("Orion", "Lyra", "Andromeda", "Phoenix")))
                // Draco is inactive and never suggested.
                .andExpect(jsonPath("$[*].rooms[*].name", not(hasItem("Draco"))));
    }

    @Test
    @DisplayName("Rooms too small for the group are not suggested")
    void capacityFilter() throws Exception {
        // 5 attendees: Orion (4) is too small, Vega (6) fits.
        mvc.perform(get("/api/availability/free-slots").param("date", DAY).param("duration", "30")
                        .param("attendees", "p1@example.com,p2@example.com,p3@example.com,p4@example.com,p5@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].rooms[*].name", not(hasItem("Orion"))))
                .andExpect(jsonPath("$[0].rooms[0].name").value("Vega"));
    }

    @Test
    @DisplayName("Cancelled bookings don't make anyone busy")
    void cancelledBookingsAreIgnored() throws Exception {
        long id = book("Orion", A, "10:00", "11:00");
        mvc.perform(delete("/api/bookings/{id}", id)).andExpect(status().isNoContent());

        freeSlots(30, A)
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].start").value(DAY + "T09:00:00"))
                .andExpect(jsonPath("$[0].end").value(DAY + "T18:00:00"));
    }

    @Test
    @DisplayName("An attendee (not only the organiser) is busy; emails match case-insensitively")
    void attendeesAreBusyToo() throws Exception {
        Map<String, Object> body = request("Orion", "org@example.com", "10:00", "12:00");
        body.put("attendees", List.of(A));
        postBooking(body).andExpect(status().isCreated());

        freeSlots(30, "A@Example.com")
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].end").value(DAY + "T10:00:00"))
                .andExpect(jsonPath("$[1].start").value(DAY + "T12:00:00"));
    }

    @Test
    @DisplayName("Invalid input is 400 per field: duration, attendee email, missing attendees, past date")
    void validation() throws Exception {
        freeSlots(0, A).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("duration"));
        freeSlots(30, "not-an-email").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("attendees"));
        mvc.perform(get("/api/availability/free-slots").param("date", DAY).param("duration", "30"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("attendees"));
        mvc.perform(get("/api/availability/free-slots").param("date", "2026-12-20").param("duration", "30")
                        .param("attendees", A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("date"));
    }

    // --- helpers -------------------------------------------------------------------------------

    private ResultActions freeSlots(int duration, String... attendees) throws Exception {
        return mvc.perform(get("/api/availability/free-slots").param("date", DAY)
                .param("duration", String.valueOf(duration)).param("attendees", attendees));
    }

    private long book(String room, String organiser, String start, String end) throws Exception {
        String body = postBooking(request(room, organiser, start, end))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    private Map<String, Object> request(String room, String organiser, String start, String end) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("roomId", rooms.findAll().stream().filter(r -> r.getName().equals(room)).findFirst().orElseThrow().getId());
        body.put("title", "Meeting");
        body.put("organiserEmail", organiser);
        body.put("attendees", List.of());
        body.put("start", DAY + "T" + start);
        body.put("end", DAY + "T" + end);
        return body;
    }

    private ResultActions postBooking(Map<String, Object> body) throws Exception {
        return mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }
}
