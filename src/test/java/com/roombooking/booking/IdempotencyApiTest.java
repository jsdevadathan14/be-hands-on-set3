package com.roombooking.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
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
class IdempotencyApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired BookingRepository bookings;
    @Autowired RoomRepository rooms;

    @BeforeEach
    void cleanBookings() {
        bookings.deleteAll();
    }

    @Test
    @DisplayName("Q2-AC3: retrying the same booking request with the same Idempotency-Key creates only one booking")
    void retryCreatesOneBooking() throws Exception {
        Map<String, Object> body = request("10:00", "11:00");

        long first = idOf(create("key-123", body)
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replayed")));
        long retried = idOf(create("key-123", body)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(header().string("Location", "/api/bookings/" + first)));

        assertThat(retried).isEqualTo(first);
        assertThat(bookings.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("A retry matches after normalisation (email case, attendee order)")
    void retryMatchesNormalisedRequest() throws Exception {
        Map<String, Object> body = request("10:00", "11:00");
        body.put("attendees", List.of("ravi@example.com", "meera@example.com"));
        create("key-norm", body).andExpect(status().isCreated());

        body.put("organiserEmail", "ASHA@example.com");
        body.put("attendees", List.of("Meera@example.com", "ravi@example.com"));
        create("key-norm", body).andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"));
        assertThat(bookings.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Reusing a key for a different request is 409, and nothing new is stored")
    void keyReusedForDifferentRequest() throws Exception {
        create("key-abc", request("10:00", "11:00")).andExpect(status().isCreated());

        create("key-abc", request("14:00", "15:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("Idempotency-Key 'key-abc'")));
        assertThat(bookings.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Without a key a repeated request is a new request: it overlaps the first and gets 409")
    void withoutKeyRetryIsAnOverlap() throws Exception {
        create(null, request("10:00", "11:00")).andExpect(status().isCreated());
        create(null, request("10:00", "11:00")).andExpect(status().isConflict());
        assertThat(bookings.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Different keys for different times create separate bookings")
    void differentKeysAreIndependent() throws Exception {
        create("key-1", request("10:00", "11:00")).andExpect(status().isCreated());
        create("key-2", request("11:00", "12:00")).andExpect(status().isCreated());
        assertThat(bookings.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("An Idempotency-Key over 100 characters is 400")
    void keyTooLong() throws Exception {
        create("k".repeat(101), request("10:00", "11:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("idempotencyKey"));
    }

    // --- helpers -------------------------------------------------------------------------------

    private Map<String, Object> request(String start, String end) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("roomId", rooms.findAll().stream().filter(r -> r.getName().equals("Lyra")).findFirst().orElseThrow().getId());
        body.put("title", "Design review");
        body.put("organiserEmail", "asha@example.com");
        body.put("attendees", List.of());
        body.put("start", "2026-12-22T" + start);
        body.put("end", "2026-12-22T" + end);
        return body;
    }

    private ResultActions create(String key, Map<String, Object> body) throws Exception {
        var request = post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mvc.perform(request);
    }

    private long idOf(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
}
