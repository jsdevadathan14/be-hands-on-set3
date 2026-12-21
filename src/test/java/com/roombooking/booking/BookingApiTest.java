package com.roombooking.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.roombooking.room.Room;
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
class BookingApiTest {

    private static final String DAY = "2026-12-22"; // the clock is pinned to 2026-12-21 08:00

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired BookingRepository bookings;
    @Autowired RoomRepository rooms;

    @BeforeEach
    void cleanBookings() {
        bookings.deleteAll();
    }

    // --- acceptance criteria -------------------------------------------------------------------

    @Test
    @DisplayName("Q1-AC1: 10:00–11:00 then 10:30–11:30 in the same room is 409; 11:00–12:00 afterwards is 201")
    void overlapIsRejectedAndBackToBackIsAllowed() throws Exception {
        long orion = roomId("Orion");
        long first = idOf(book(orion, "10:00", "11:00").andExpect(status().isCreated()));

        book(orion, "10:30", "11:30")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(containsString("booking " + first)))
                .andExpect(jsonPath("$.message").value(containsString("10:00–11:00")));

        book(orion, "11:00", "12:00").andExpect(status().isCreated());
        assertThat(bookings.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("Q1-AC2: a booking covering an existing one (09:00–12:00 over 10:00–10:30) is rejected")
    void coveringBookingIsRejected() throws Exception {
        long orion = roomId("Orion");
        long inner = idOf(book(orion, "10:00", "10:30").andExpect(status().isCreated()));

        book(orion, "09:00", "12:00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("booking " + inner)));
        assertThat(bookings.count()).isEqualTo(1);
    }

    // --- overlap edge cases ----------------------------------------------------------------------

    @Test
    @DisplayName("A booking inside an existing one, and one ending exactly at its start, behave correctly")
    void insideIsRejectedEndingAtStartIsAllowed() throws Exception {
        long orion = roomId("Orion");
        book(orion, "10:00", "12:00").andExpect(status().isCreated());

        book(orion, "10:30", "11:00").andExpect(status().isConflict());
        book(orion, "09:00", "10:00").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("The same time in a different room is allowed")
    void otherRoomIsIndependent() throws Exception {
        book(roomId("Orion"), "10:00", "11:00").andExpect(status().isCreated());
        book(roomId("Vega"), "10:00", "11:00").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("A cancelled booking no longer blocks the room")
    void cancelledBookingFreesTheRoom() throws Exception {
        long orion = roomId("Orion");
        long id = idOf(book(orion, "10:00", "11:00").andExpect(status().isCreated()));

        mvc.perform(delete("/api/bookings/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/bookings/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        book(orion, "10:00", "11:00").andExpect(status().isCreated());
        mvc.perform(delete("/api/bookings/{id}", id)).andExpect(status().isNoContent()); // idempotent
    }

    // --- create / get / list -------------------------------------------------------------------

    @Test
    @DisplayName("Create returns 201 with Location; the organiser is always an attendee, emails normalised")
    void createAndGet() throws Exception {
        Map<String, Object> body = request(roomId("Vega"), "10:00", "11:00");
        body.put("organiserEmail", "Asha@Example.com");
        body.put("attendees", List.of("ravi@example.com", "ASHA@example.com", "ravi@example.com"));

        ResultActions created = postBooking(body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.organiserEmail").value("asha@example.com"))
                .andExpect(jsonPath("$.attendees", hasSize(2)))
                .andExpect(jsonPath("$.roomName").value("Vega"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").exists());
        long id = idOf(created);
        created.andExpect(header().string("Location", "/api/bookings/" + id));

        mvc.perform(get("/api/bookings/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.start").value(DAY + "T10:00:00"))
                .andExpect(jsonPath("$.attendees[0]").value("asha@example.com"))
                .andExpect(jsonPath("$.attendees[1]").value("ravi@example.com"));
    }

    @Test
    @DisplayName("A room's bookings for a date are listed in time order, without cancelled or other-day ones")
    void listForRoomAndDate() throws Exception {
        long orion = roomId("Orion");
        book(orion, "14:00", "15:00").andExpect(status().isCreated());
        book(orion, "09:00", "10:00").andExpect(status().isCreated());
        long cancelled = idOf(book(orion, "12:00", "13:00").andExpect(status().isCreated()));
        book(orion, "11:00", "12:00").andExpect(status().isCreated());
        book(roomId("Vega"), "10:00", "11:00").andExpect(status().isCreated());
        postBooking(request(orion, "2026-12-23T10:00", "2026-12-23T11:00")).andExpect(status().isCreated());
        mvc.perform(delete("/api/bookings/{id}", cancelled)).andExpect(status().isNoContent());

        mvc.perform(get("/api/rooms/{roomId}/bookings", orion).param("date", DAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].start").value(DAY + "T09:00:00"))
                .andExpect(jsonPath("$[1].start").value(DAY + "T11:00:00"))
                .andExpect(jsonPath("$[2].start").value(DAY + "T14:00:00"));
    }

    @Test
    @DisplayName("At least 5 rooms are seeded on startup")
    void roomsAreSeeded() throws Exception {
        mvc.perform(get("/api/rooms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(5)));
    }

    // --- validation (400) ----------------------------------------------------------------------

    @Test
    @DisplayName("Invalid input returns 400 with a message per invalid field")
    void beanValidationPerField() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("roomId", roomId("Orion"));
        body.put("title", " ");
        body.put("organiserEmail", "not-an-email");
        body.put("end", DAY + "T11:00");

        postBooking(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("title")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("organiserEmail")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("start")));
    }

    @Test
    @DisplayName("Time rules: off-grid, outside hours, too long and in the past are 400 per field")
    void timeRules() throws Exception {
        long orion = roomId("Orion");
        book(orion, "10:10", "11:00").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("start"));
        book(orion, "17:00", "18:30").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("end"));
        book(orion, "09:00", "13:15").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].message").value("booking can last at most 4 hours"));
        postBooking(request(orion, "2026-12-20T10:00", "2026-12-20T11:00")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].message").value("must not be in the past"));
        postBooking(request(orion, DAY + "T17:00", "2026-12-23T09:00")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].message", hasItem("must be on the same day as start")));
        assertThat(bookings.count()).isZero();
    }

    @Test
    @DisplayName("More attendees than the room's capacity is 400; the organiser counts once")
    void capacity() throws Exception {
        Room orion = rooms.findAll().stream().filter(r -> r.getName().equals("Orion")).findFirst().orElseThrow();
        assertThat(orion.getCapacity()).isEqualTo(4);

        Map<String, Object> tooMany = request(orion.getId(), "10:00", "11:00");
        tooMany.put("attendees", List.of("a@example.com", "b@example.com", "c@example.com", "d@example.com"));
        postBooking(tooMany).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("attendees"));

        Map<String, Object> exactlyFull = request(orion.getId(), "10:00", "11:00");
        exactlyFull.put("attendees", List.of("a@example.com", "b@example.com", "c@example.com", "asha@example.com"));
        postBooking(exactlyFull).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("An inactive room can't be booked")
    void inactiveRoom() throws Exception {
        book(roomId("Draco"), "10:00", "11:00").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("roomId"));
    }

    @Test
    @DisplayName("Malformed JSON and a malformed date are 400 in the ApiError format")
    void malformedInput() throws Exception {
        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors").isArray());
        mvc.perform(get("/api/rooms/{roomId}/bookings", roomId("Orion")).param("date", "22-12-2026"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("date"));
    }

    // --- not found (404) -----------------------------------------------------------------------

    @Test
    @DisplayName("Unknown room or booking returns 404 in the ApiError format")
    void notFound() throws Exception {
        book(999_999L, "10:00", "11:00").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Room 999999 not found"));
        mvc.perform(get("/api/bookings/{id}", 999_999)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Not Found"));
        mvc.perform(delete("/api/bookings/{id}", 999_999)).andExpect(status().isNotFound());
        mvc.perform(get("/api/rooms/{roomId}/bookings", 999_999).param("date", DAY))
                .andExpect(status().isNotFound());
    }

    // --- helpers -------------------------------------------------------------------------------

    private long roomId(String name) {
        return rooms.findAll().stream().filter(r -> r.getName().equals(name)).findFirst().orElseThrow().getId();
    }

    private Map<String, Object> request(long roomId, String start, String end) {
        String s = start.contains("T") ? start : DAY + "T" + start;
        String e = end.contains("T") ? end : DAY + "T" + end;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("roomId", roomId);
        body.put("title", "Planning");
        body.put("organiserEmail", "asha@example.com");
        body.put("attendees", List.of());
        body.put("start", s);
        body.put("end", e);
        return body;
    }

    private ResultActions book(long roomId, String start, String end) throws Exception {
        return postBooking(request(roomId, start, end));
    }

    private ResultActions postBooking(Map<String, Object> body) throws Exception {
        return mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private long idOf(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
}
