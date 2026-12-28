package com.example.booking_service;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.example.booking_service.InventoryStub.ERROR;
import static com.example.booking_service.InventoryStub.HANGS;
import static com.example.booking_service.InventoryStub.NO_SUCH_EVENT;
import static com.example.booking_service.InventoryStub.PROXY_404;
import static com.example.booking_service.InventoryStub.SOLD_OUT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BookingApiIT extends IntegrationTest {

    @Test
    void bookThenConfirmPublishesOneEventCarryingTheCorrelationId() throws Exception {
        long id = createPending("alice");
        assertThat(statusOf(id)).isEqualTo("PENDING");

        mvc.perform(post("/bookings/" + id + "/confirm").with(jwt().jwt(j -> j.subject("alice")))
                        .header("X-Correlation-Id", "corr-42"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        confirm("alice", id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));

        await().until(() -> !published.of(id).isEmpty());
        assertThat(recordedEvents(id)).containsExactly("booking.confirmed");
        assertThat(published.of(id).getFirst().correlationId()).isEqualTo("corr-42");
    }

    @Test
    void repeatingARequestReturnsTheSameBooking() throws Exception {
        String key = newKey();
        String first = create("alice", key, 1, 2).andReturn().getResponse().getContentAsString();
        String second = create("alice", key, 1, 2).andReturn().getResponse().getContentAsString();

        assertThat(json.readTree(second)).isEqualTo(json.readTree(first));
        assertThat(INVENTORY.receivedReservationIds()).hasSize(1);

        create("alice", key, 1, 3).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        // Keys are private to a user.
        assertThat(idOf(create("bob", key, 1, 2).andReturn())).isNotEqualTo(json.readTree(first).get("id").asLong());
    }

    @Test
    void simultaneousDuplicatesCreateOneBookingAndOneReservation() throws Exception {
        String key = newKey();
        List<Callable<Long>> calls = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            calls.add(() -> idOf(create("alice", key, 1, 2).andExpect(status().isOk()).andReturn()));
        }
        HashSet<Long> ids = new HashSet<>();
        try (var pool = Executors.newFixedThreadPool(20)) {
            for (Future<Long> result : pool.invokeAll(calls)) {
                ids.add(result.get());
            }
        }

        assertThat(ids).hasSize(1);
        assertThat(new HashSet<>(INVENTORY.receivedReservationIds())).hasSize(1);
    }

    @Test
    void refusalsAreFinalAndStillReleaseTheReservation() throws Exception {
        INVENTORY.willReply(SOLD_OUT);
        String key = newKey();
        create("carol", key, 77, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SOLD_OUT"));
        create("carol", key, 77, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SOLD_OUT"));

        long id = jdbc.sql("SELECT id FROM bookings WHERE idempotency_key = :key").param("key", key)
                .query(Long.class).single();
        assertThat(statusOf(id)).isEqualTo("REJECTED");
        assertThat(recordedEvents(id)).containsExactly("booking.failed");

        INVENTORY.willReply(NO_SUCH_EVENT);
        create("carol", newKey(), 78, 1).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EVENT_NOT_FOUND"));
    }

    @Test
    void aSingleInventoryFailureIsRetriedInvisibly() throws Exception {
        INVENTORY.willReply(ERROR);
        create("alice", newKey(), 1, 1).andExpect(status().isOk());
        assertThat(INVENTORY.receivedReservationIds()).hasSize(2);
        assertThat(new HashSet<>(INVENTORY.receivedReservationIds())).hasSize(1);
    }

    @Test
    void afterATimeoutTheClientCanFinishTheSameBooking() throws Exception {
        INVENTORY.willReply(HANGS, HANGS);
        String key = newKey();
        create("alice", key, 1, 1).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("INVENTORY_UNAVAILABLE"));

        create("alice", key, 1, 1).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(INVENTORY.receivedReservationIds()).hasSize(3);
        assertThat(new HashSet<>(INVENTORY.receivedReservationIds())).hasSize(1);
    }

    @Test
    void a404ThatInventoryDidNotSendIsNotTreatedAsAnAnswer() throws Exception {
        INVENTORY.willReply(PROXY_404);
        create("alice", newKey(), 1, 1).andExpect(status().isServiceUnavailable());
    }

    @Test
    void bookingsAreVisibleToTheirOwnerOnly() throws Exception {
        long id = createPending("alice");

        mvc.perform(get("/bookings/" + id).with(jwt().jwt(j -> j.subject("alice")))).andExpect(status().isOk());
        mvc.perform(get("/bookings/" + id).with(jwt().jwt(j -> j.subject("mallory")))).andExpect(status().isNotFound());
        confirm("mallory", id).andExpect(status().isNotFound());
        mvc.perform(get("/bookings/" + id)).andExpect(status().isUnauthorized());
        assertThat(statusOf(id)).isEqualTo("PENDING");
    }

    @Test
    void cancellingPublishesOneReleaseAndIsFinal() throws Exception {
        long id = createPending("alice");
        cancel("mallory", id).andExpect(status().isNotFound());

        cancel("alice", id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        cancel("alice", id).andExpect(status().isOk());
        confirm("alice", id).andExpect(status().isConflict());

        await().until(() -> !published.of(id).isEmpty());
        assertThat(recordedEvents(id)).containsExactly("booking.cancelled");
    }

    @Test
    void aConfirmedBookingCannotBeCancelled() throws Exception {
        long id = createPending("alice");
        confirm("alice", id).andExpect(status().isOk());

        cancel("alice", id).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_CANCELLABLE"));
        assertThat(recordedEvents(id)).containsExactly("booking.confirmed");
    }

    @Test
    void listsOnlyTheCallersBookingsNewestFirst() throws Exception {
        String user = "list-" + newKey();
        long first = createPending(user);
        long second = createPending(user);
        long third = createPending(user);
        createPending("mallory");

        mvc.perform(get("/bookings").with(jwt().jwt(j -> j.subject(user)))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(contains((int) third, (int) second, (int) first)));
        mvc.perform(get("/bookings?page=1&size=2").with(jwt().jwt(j -> j.subject(user)))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(contains((int) first)));
        mvc.perform(get("/bookings?size=101").with(jwt())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.size").exists());
        mvc.perform(get("/bookings")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidRequestsAreRejected() throws Exception {
        create("alice", newKey(), 1, -5).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.ticketCount").exists());
        create("alice", newKey(), 1, 11).andExpect(status().isBadRequest());
        create("alice", "k".repeat(65), 1, 1).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.idempotencyKey").exists());
        mvc.perform(post("/bookings").with(jwt()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventId\":1,\"ticketCount\":1}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        assertThat(INVENTORY.receivedReservationIds()).isEmpty();
    }

    @Test
    void operationalEndpointsWork() throws Exception {
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/api-docs")).andExpect(status().isOk());
    }
}
