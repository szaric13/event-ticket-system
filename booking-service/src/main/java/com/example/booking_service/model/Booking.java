package com.example.booking_service.model;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * A booking and the rules for how it may change state.
 *
 * <p>Transitions return whether they applied. Callers must hold the row lock, otherwise two transactions
 * could both see the old state.
 */
@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String userId;

    private Long eventId;

    private int ticketCount;

    @Enumerated(EnumType.STRING)
    private BookingStatus status;

    /** Identifies the hold in Inventory. Chosen here, before the first call, so retries can repeat it. */
    private UUID reservationId;

    private String idempotencyKey;

    private Instant expiresAt;

    private String rejectionCode;

    private String correlationId;

    private Instant createdAt;

    private Instant updatedAt;

    protected Booking() {
    }

    public Booking(String userId, String idempotencyKey, Long eventId, int ticketCount, String correlationId,
                   Instant now, Instant reserveDeadline) {
        this.userId = userId;
        this.idempotencyKey = idempotencyKey;
        this.eventId = eventId;
        this.ticketCount = ticketCount;
        this.correlationId = correlationId;
        this.reservationId = UUID.randomUUID();
        this.status = BookingStatus.RESERVING;
        this.expiresAt = reserveDeadline;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public boolean ticketsHeld(Instant now, Instant holdUntil) {
        if (status != BookingStatus.RESERVING) {
            return false;
        }
        expiresAt = holdUntil;
        return moveTo(BookingStatus.PENDING, now);
    }

    public boolean reject(String code, Instant now) {
        if (status != BookingStatus.RESERVING) {
            return false;
        }
        rejectionCode = code;
        return moveTo(BookingStatus.REJECTED, now);
    }

    public boolean confirm(Instant now) {
        return status == BookingStatus.PENDING && now.isBefore(expiresAt) && moveTo(BookingStatus.CONFIRMED, now);
    }

    /** Only a hold can be cancelled. Undoing a confirmed booking would need a refund. */
    public boolean cancel(Instant now) {
        return status == BookingStatus.PENDING && moveTo(BookingStatus.CANCELLED, now);
    }

    /** Ends an open booking whose deadline has passed. */
    public boolean lapse(Instant now) {
        if (now.isBefore(expiresAt)) {
            return false;
        }
        return switch (status) {
            case RESERVING -> moveTo(BookingStatus.FAILED, now);
            case PENDING -> moveTo(BookingStatus.EXPIRED, now);
            default -> false;
        };
    }

    private boolean moveTo(BookingStatus next, Instant now) {
        status = next;
        updatedAt = now;
        return true;
    }

    public boolean isSameRequest(Long eventId, int ticketCount) {
        return this.eventId.equals(eventId) && this.ticketCount == ticketCount;
    }

    public Long getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public Long getEventId() {
        return eventId;
    }

    public int getTicketCount() {
        return ticketCount;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public UUID getReservationId() {
        return reservationId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public String getRejectionCode() {
        return rejectionCode;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
