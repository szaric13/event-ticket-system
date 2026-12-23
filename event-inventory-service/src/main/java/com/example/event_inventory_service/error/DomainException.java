package com.example.event_inventory_service.error;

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

    public static DomainException eventNotFound(Long eventId) {
        return new DomainException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND", "Event " + eventId + " does not exist");
    }

    public static DomainException soldOut(Long eventId) {
        return new DomainException(HttpStatus.CONFLICT, "SOLD_OUT",
                "Event " + eventId + " does not have enough tickets left");
    }

    public static DomainException reservationReleased() {
        return new DomainException(HttpStatus.CONFLICT, "RESERVATION_RELEASED",
                "This reservation was already released");
    }

    public static DomainException reservationMismatch() {
        return new DomainException(HttpStatus.CONFLICT, "RESERVATION_MISMATCH",
                "This reservation id was already used for a different request");
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
