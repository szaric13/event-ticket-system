package com.example.event_inventory_service.service;

import com.example.event_inventory_service.error.DomainException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * The system of record for who holds tickets.
 *
 * <p>Written in SQL because correctness rests on the exact statements: each state change is a single
 * conditional write whose row count says whether it happened.
 */
@Repository
public class ReservationLedger {

    public record Reservation(UUID id, Long eventId, int quantity, String status) {

        boolean isHeld() {
            return "HELD".equals(status);
        }
    }

    private final JdbcClient jdbc;

    public ReservationLedger(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Reservation> find(UUID id) {
        return jdbc.sql("SELECT id, event_id, quantity, status FROM reservations WHERE id = :id")
                .param("id", id)
                .query(Reservation.class)
                .optional();
    }

    public Optional<Integer> available(Long eventId) {
        return jdbc.sql("SELECT capacity - reserved FROM events WHERE id = :id")
                .param("id", eventId)
                .query(Integer.class)
                .optional();
    }

    /**
     * Holds tickets, all or nothing.
     *
     * @return false when a reservation with this id already exists, in which case nothing changed
     */
    @Transactional
    public boolean hold(UUID id, Long eventId, int quantity) {
        if (available(eventId).isEmpty()) {
            throw DomainException.eventNotFound(eventId);
        }
        // Insert before touching the event: the contended event row then stays locked only until commit.
        int inserted = jdbc.sql("""
                        INSERT INTO reservations (id, event_id, quantity, status)
                        VALUES (:id, :eventId, :quantity, 'HELD')
                        ON CONFLICT (id) DO NOTHING""")
                .param("id", id).param("eventId", eventId).param("quantity", quantity)
                .update();
        if (inserted == 0) {
            return false;
        }
        // Check and decrement in one statement. PostgreSQL re-evaluates the WHERE clause after waiting for
        // the row lock, so concurrent transactions cannot both take the last ticket.
        int updated = jdbc.sql("""
                        UPDATE events SET reserved = reserved + :quantity
                        WHERE id = :eventId AND reserved + :quantity <= capacity""")
                .param("eventId", eventId).param("quantity", quantity)
                .update();
        if (updated == 0) {
            throw DomainException.soldOut(eventId); // rolls the insert back
        }
        return true;
    }

    /**
     * Releases a hold exactly once, however often it is called.
     *
     * <p>A release can overtake the reserve it belongs to: Booking gives up on a slow request that is still
     * running here. Recording a released reservation of zero tickets makes the late reserve fail instead of
     * holding tickets nobody will ever release. The insert comes first because it also waits for a
     * concurrent reserve with the same id to finish.
     *
     * @return the number of tickets returned to sale
     */
    @Transactional
    public int release(UUID id, Long eventId) {
        jdbc.sql("""
                        INSERT INTO reservations (id, event_id, quantity, status, released_at)
                        SELECT :id, e.id, 0, 'RELEASED', now() FROM events e WHERE e.id = :eventId
                        ON CONFLICT (id) DO NOTHING""")
                .param("id", id).param("eventId", eventId)
                .update();
        Optional<Integer> released = jdbc.sql("""
                        UPDATE reservations SET status = 'RELEASED', released_at = now()
                        WHERE id = :id AND event_id = :eventId AND status = 'HELD'
                        RETURNING quantity""")
                .param("id", id).param("eventId", eventId)
                .query(Integer.class)
                .optional();
        released.ifPresent(quantity ->
                jdbc.sql("UPDATE events SET reserved = reserved - :quantity WHERE id = :eventId")
                        .param("eventId", eventId).param("quantity", quantity)
                        .update());
        return released.orElse(0);
    }
}
