package com.roombooking.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.roombooking.room.RoomRepository;
import com.roombooking.support.FixedClockConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * Real HTTP against a running server, so the 20 requests are handled on 20 server threads with their
 * own transactions, as in production.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(FixedClockConfig.class)
class ConcurrentBookingTest {

    private static final int REQUESTS = 20;

    @Autowired TestRestTemplate http;
    @Autowired BookingRepository bookings;
    @Autowired RoomRepository rooms;

    @BeforeEach
    void cleanBookings() {
        bookings.deleteAll();
    }

    @Test
    @DisplayName("Q2-AC2: 20 simultaneous requests for the same room and time → 1×201, 19×409, one booking stored")
    void exactlyOneOfTwentyWins() throws Exception {
        long roomId = rooms.findAll().stream().filter(r -> r.getName().equals("Phoenix")).findFirst().orElseThrow().getId();

        List<Integer> statuses = fireSimultaneously(i -> request(roomId, "organiser" + i + "@example.com", null));

        assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(REQUESTS - 1);
        assertThat(bookings.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Q2-AC3 under load: 20 simultaneous retries with the same Idempotency-Key → one booking, all get it")
    void simultaneousRetriesCreateOneBooking() throws Exception {
        long roomId = rooms.findAll().stream().filter(r -> r.getName().equals("Phoenix")).findFirst().orElseThrow().getId();

        List<Integer> statuses = fireSimultaneously(i -> request(roomId, "asha@example.com", "retry-key-1"));

        assertThat(statuses).containsOnly(201);
        assertThat(bookings.count()).isEqualTo(1);
    }

    private HttpEntity<Map<String, Object>> request(long roomId, String organiser, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        Map<String, Object> body = Map.of(
                "roomId", roomId,
                "title", "Town hall",
                "organiserEmail", organiser,
                "start", "2026-12-22T10:00:00",
                "end", "2026-12-22T11:00:00");
        return new HttpEntity<>(body, headers);
    }

    private List<Integer> fireSimultaneously(java.util.function.IntFunction<HttpEntity<Map<String, Object>>> requestFor)
            throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(REQUESTS);
        CountDownLatch ready = new CountDownLatch(REQUESTS);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                HttpEntity<Map<String, Object>> entity = requestFor.apply(i);
                results.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return http.postForEntity("/api/bookings", entity, String.class).getStatusCode().value();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown(); // release all 20 at once
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : results) {
                statuses.add(f.get(30, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }
}
