package com.example.booking_service.error;

import org.springframework.http.HttpStatus;

/** A request that was understood but cannot be fulfilled. {@code code} is part of the API contract. */
public class DomainException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    private DomainException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static DomainException bookingNotFound(Long id) {
        return new DomainException(HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND", "Booking " + id + " does not exist");
    }

    public static DomainException refusedByInventory(String code) {
        return "EVENT_NOT_FOUND".equals(code)
                ? new DomainException(HttpStatus.NOT_FOUND, code, "The event does not exist")
                : new DomainException(HttpStatus.CONFLICT, code, "The tickets could not be reserved");
    }

    public static DomainException inventoryUnavailable() {
        return new DomainException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_UNAVAILABLE",
                "Ticket reservation is temporarily unavailable. Retry with the same Idempotency-Key.");
    }

    public static DomainException bookingFailed() {
        return new DomainException(HttpStatus.CONFLICT, "BOOKING_FAILED",
                "This booking attempt was abandoned. Start again with a new Idempotency-Key.");
    }

    public static DomainException idempotencyKeyReused() {
        return new DomainException(HttpStatus.UNPROCESSABLE_CONTENT, "IDEMPOTENCY_KEY_REUSED",
                "This Idempotency-Key was already used for a different request");
    }

    public static DomainException notConfirmable() {
        return new DomainException(HttpStatus.CONFLICT, "BOOKING_NOT_CONFIRMABLE",
                "The booking has expired or was never completed");
    }

    public static DomainException notCancellable() {
        return new DomainException(HttpStatus.CONFLICT, "BOOKING_NOT_CANCELLABLE",
                "Only a booking that is waiting for confirmation can be cancelled");
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
