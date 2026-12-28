package com.example.booking_service.model;

public enum BookingStatus {
    /** Recorded, but Inventory has not given a definite answer yet. */
    RESERVING,
    /** Tickets are held until {@code expiresAt}. */
    PENDING,
    CONFIRMED,
    /** Given up by the customer before confirming. */
    CANCELLED,
    /** Not confirmed in time. */
    EXPIRED,
    /** Inventory refused: sold out, or no such event. */
    REJECTED,
    /** Inventory never gave a definite answer. */
    FAILED
}
