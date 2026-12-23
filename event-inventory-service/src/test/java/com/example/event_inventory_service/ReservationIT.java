package com.example.event_inventory_service;

import com.example.event_inventory_service.error.DomainException;
import com.example.event_inventory_service.service.ReservationLedger;
import com.example.event_inventory_service.service.ReservationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReservationIT extends IntegrationTest {

    @Autowired
    ReservationService service;
    @Autowired
    ReservationLedger ledger;
    @Autowired
    StringRedisTemplate redis;

    @Test
    void neverSellsMoreThanCapacityUnderContention() throws Exception {
        Long event = createEvent(50);

        List<String> outcomes = race(300, i -> reserve(UUID.randomUUID(), event, 1));

        assertThat(outcomes).filteredOn("HELD"::equals).hasSize(50);
        assertThat(outcomes).filteredOn("SOLD_OUT"::equals).hasSize(250);
        assertThat(reserved(event)).isEqualTo(50);
        assertThat(heldTickets(event)).isEqualTo(50);
        assertThat(redis.opsForValue().get(key(event))).isEqualTo("0");
    }

    @Test
    void databaseRefusesToOversellWhenTheRedisCounterIsWrong() throws Exception {
        Long event = createEvent(5);
        redis.opsForValue().set(key(event), "1000");

        List<String> outcomes = race(100, i -> reserve(UUID.randomUUID(), event, 1));

        assertThat(outcomes).filteredOn("HELD"::equals).hasSize(5);
        assertThat(reserved(event)).isEqualTo(5);
    }

    @Test
    void keepsWorkingWithoutOversellingWhileRedisIsUnresponsive() throws Exception {
        Long event = createEvent(3);
        var docker = REDIS.getDockerClient();
        docker.pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            List<String> outcomes = race(8, i -> reserve(UUID.randomUUID(), event, 1));
            assertThat(outcomes).filteredOn("HELD"::equals).hasSize(3);
            assertThat(reserved(event)).isEqualTo(3);
        } finally {
            docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
    }

    @Test
    void concurrentRetriesOfOneReservationHoldTicketsOnce() throws Exception {
        Long event = createEvent(100);
        UUID id = UUID.randomUUID();

        List<String> outcomes = race(20, i -> reserve(id, event, 2));

        assertThat(outcomes).containsOnly("HELD");
        assertThat(reserved(event)).isEqualTo(2);
        assertThat(redis.opsForValue().get(key(event))).isEqualTo("98");
    }

    /**
     * Each concurrent retry takes from the gate before the ledger recognises it, so near the limit some are
     * told SOLD_OUT although one of them succeeded. Callers must therefore release after a refusal too.
     */
    @Test
    void concurrentRetriesNearTheLimitMayBeRefusedButNeverHoldTwice() throws Exception {
        Long event = createEvent(10);
        UUID id = UUID.randomUUID();

        List<String> outcomes = race(20, i -> reserve(id, event, 2));

        assertThat(outcomes).contains("HELD").allMatch(o -> o.equals("HELD") || o.equals("SOLD_OUT"));
        assertThat(reserved(event)).isEqualTo(2);
        assertThat(redis.opsForValue().get(key(event))).isEqualTo("8");
    }

    @Test
    void retrySucceedsEvenAfterTheEventSoldOut() {
        Long event = createEvent(1);
        UUID id = UUID.randomUUID();
        service.reserve(id, event, 1);

        assertThat(reserve(UUID.randomUUID(), event, 1)).isEqualTo("SOLD_OUT");
        assertThat(reserve(id, event, 1)).isEqualTo("HELD");
    }

    @Test
    void rejectsReuseOfAReservationIdForADifferentRequest() {
        Long event = createEvent(10);
        UUID id = UUID.randomUUID();
        service.reserve(id, event, 1);

        assertThat(reserve(id, event, 2)).isEqualTo("RESERVATION_MISMATCH");
    }

    @Test
    void concurrentReleasesReturnTicketsOnce() throws Exception {
        Long event = createEvent(10);
        UUID id = UUID.randomUUID();
        service.reserve(id, event, 4);

        race(20, i -> {
            service.release(id, event);
            return "";
        });

        assertThat(reserved(event)).isZero();
        assertThat(redis.opsForValue().get(key(event))).isEqualTo("10");
    }

    @Test
    void releaseThatOvertakesItsReserveStillWins() {
        Long event = createEvent(10);
        UUID id = UUID.randomUUID();

        service.release(id, event);

        assertThat(reserve(id, event, 2)).isEqualTo("RESERVATION_RELEASED");
        assertThat(reserved(event)).isZero();
    }

    @Test
    void racingReserveAndReleaseNeverLeaksTickets() throws Exception {
        Long event = createEvent(1000);
        List<UUID> ids = IntStream.range(0, 100).mapToObj(i -> UUID.randomUUID()).toList();

        race(200, i -> {
            UUID id = ids.get(i / 2);
            if (i % 2 == 0) {
                return reserve(id, event, 1);
            }
            service.release(id, event);
            return "";
        });

        assertThat(reserved(event)).isZero();
        assertThat(heldTickets(event)).isZero();
    }

    @Test
    void databaseConstraintBlocksAnOversoldEvent() {
        Long event = createEvent(5);
        assertThatThrownBy(() -> jdbc.sql("UPDATE events SET reserved = 6 WHERE id = :id").param("id", event).update())
                .hasMessageContaining("events_reserved_within_capacity");
    }

    private String reserve(UUID id, Long event, int quantity) {
        try {
            service.reserve(id, event, quantity);
            return "HELD";
        } catch (DomainException e) {
            return e.getCode();
        }
    }

    private static String key(Long event) {
        return "inventory:event:" + event + ":available";
    }

    private interface Attempt {
        String run(int index);
    }

    /** Runs all attempts at once and returns their results. */
    private static List<String> race(int attempts, Attempt attempt) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(Math.min(attempts, 64))) {
            List<Callable<String>> tasks = new ArrayList<>();
            IntStream.range(0, attempts).forEach(i -> tasks.add(() -> {
                start.await();
                return attempt.run(i);
            }));
            List<Future<String>> futures = tasks.stream().map(pool::submit).toList();
            start.countDown();
            List<String> results = new ArrayList<>();
            for (Future<String> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }
}
