package com.example.booking_service;

import com.example.booking_service.service.BookingLifecycle;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ExpiryIT extends IntegrationTest {

    @Autowired
    BookingLifecycle lifecycle;

    @Test
    void anOverdueBookingExpiresAndCannotBeConfirmed() throws Exception {
        long id = createPending("alice");
        makeOverdue(id);

        await().until(() -> !published.of(id).isEmpty());
        assertThat(statusOf(id)).isEqualTo("EXPIRED");
        assertThat(published.of(id).getFirst().type()).isEqualTo("booking.expired");
        confirm("alice", id).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_CONFIRMABLE"));
    }

    /** The original system returned these tickets once per running instance. */
    @Test
    void concurrentSweepsExpireEachBookingExactlyOnce() throws Exception {
        String user = "sweep-" + newKey();
        jdbc.sql("""
                INSERT INTO bookings (user_id, idempotency_key, event_id, ticket_count, status, reservation_id,
                                      expires_at, created_at, updated_at)
                SELECT :user, i::text, 1, 1, 'PENDING', gen_random_uuid(), now(), now(), now()
                FROM generate_series(1, 500) i""").param("user", user).update();

        List<Callable<Integer>> sweeps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            sweeps.add(() -> lifecycle.endOverdue(50));
        }
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (var result : pool.invokeAll(sweeps)) {
                result.get();
            }
        }
        await().until(() -> count("SELECT count(*) FROM bookings WHERE status = 'PENDING' AND user_id = :user", user) == 0);

        assertThat(count("SELECT count(*) FROM outbox_events WHERE payload::json ->> 'userId' = :user", user))
                .isEqualTo(500);
    }

    @Test
    void confirmingAndExpiringAtTheSameMomentHasOneWinner() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            ids.add(createPending("alice"));
        }
        // Deadlines spread over the next 300 ms, while the sweep runs every 100 ms.
        jdbc.sql("UPDATE bookings SET expires_at = now() + (id % 30) * interval '10 milliseconds' WHERE id IN (:ids)")
                .param("ids", ids).update();
        List<Callable<Integer>> confirms = new ArrayList<>();
        for (long id : ids) {
            confirms.add(() -> confirm("alice", id).andReturn().getResponse().getStatus());
        }
        try (var pool = Executors.newFixedThreadPool(4)) {
            pool.invokeAll(confirms);
        }

        await().until(() -> ids.stream().noneMatch(id -> statusOf(id).equals("PENDING")));
        assertThat(ids).allSatisfy(id ->
                assertThat(recordedEvents(id)).containsExactly("booking." + statusOf(id).toLowerCase()));
    }

    @Test
    void confirmingAndCancellingAtTheSameMomentHasOneWinner() throws Exception {
        List<Long> ids = new ArrayList<>();
        List<Callable<Integer>> calls = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            long id = createPending("alice");
            ids.add(id);
            calls.add(() -> confirm("alice", id).andReturn().getResponse().getStatus());
            calls.add(() -> cancel("alice", id).andReturn().getResponse().getStatus());
        }
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (var result : pool.invokeAll(calls)) {
                assertThat(result.get()).isIn(200, 409);
            }
        }

        assertThat(ids).allSatisfy(id -> {
            assertThat(statusOf(id)).isIn("CONFIRMED", "CANCELLED");
            assertThat(recordedEvents(id)).containsExactly("booking." + statusOf(id).toLowerCase());
        });
    }

    @Test
    void aBookingThatNeverHeardFromInventoryIsAbandonedAndReleased() throws Exception {
        INVENTORY.willReply(InventoryStub.ERROR, InventoryStub.ERROR);
        String key = newKey();
        create("alice", key, 1, 1).andExpect(status().isServiceUnavailable());
        long id = jdbc.sql("SELECT id FROM bookings WHERE idempotency_key = :key").param("key", key)
                .query(Long.class).single();
        assertThat(statusOf(id)).isEqualTo("RESERVING");
        makeOverdue(id);

        await().until(() -> !published.of(id).isEmpty());
        assertThat(statusOf(id)).isEqualTo("FAILED");
        assertThat(published.of(id).getFirst().type()).isEqualTo("booking.failed");
        assertThat(published.of(id).getFirst().reservationId())
                .isEqualTo(INVENTORY.receivedReservationIds().getFirst());
        create("alice", key, 1, 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_FAILED"));
    }

    private long count(String sql, String user) {
        return jdbc.sql(sql).param("user", user).query(Long.class).single();
    }
}
