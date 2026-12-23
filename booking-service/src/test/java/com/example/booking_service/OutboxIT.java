package com.example.booking_service;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OutboxIT extends IntegrationTest {

    @Test
    void confirmingWorksDuringABrokerOutageAndTheEventArrivesLater() throws Exception {
        long id = createPending("alice");
        var docker = RABBIT.getDockerClient();
        docker.pauseContainerCmd(RABBIT.getContainerId()).exec();
        try {
            confirm("alice", id).andExpect(status().isOk());
            // Longer than the confirm timeout: the relay has tried and must not have given up or lied.
            Thread.sleep(1500);
            assertThat(unpublished(id)).isEqualTo(1);
            assertThat(published.of(id)).isEmpty();
        } finally {
            docker.unpauseContainerCmd(RABBIT.getContainerId()).exec();
        }

        await().atMost(Duration.ofSeconds(30)).until(() -> !published.of(id).isEmpty() && unpublished(id) == 0);
    }

    @Test
    void aBookingIsNotConfirmedIfItsEventCannotBeRecorded() throws Exception {
        long id = createPending("alice");
        jdbc.sql("ALTER TABLE outbox_events ADD CONSTRAINT refuse_inserts CHECK (false) NOT VALID").update();
        try {
            confirm("alice", id).andExpect(status().isInternalServerError());
            assertThat(statusOf(id)).isEqualTo("PENDING");
        } finally {
            jdbc.sql("ALTER TABLE outbox_events DROP CONSTRAINT refuse_inserts").update();
        }

        confirm("alice", id).andExpect(status().isOk());
    }

    private long unpublished(long id) {
        return jdbc.sql("""
                        SELECT count(*) FROM outbox_events
                        WHERE published_at IS NULL AND (payload::json ->> 'bookingId')::bigint = :id""")
                .param("id", id).query(Long.class).single();
    }
}
