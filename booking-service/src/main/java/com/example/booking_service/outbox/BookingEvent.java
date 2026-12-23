package com.example.booking_service.outbox;

import java.time.Instant;
import java.util.UUID;

/** The published contract. Consumers ignore unknown fields, so add fields freely but never repurpose one. */
record BookingEvent(
        UUID id,
        String type,
        Instant occurredAt,
        Long bookingId,
        UUID reservationId,
        Long eventId,
        String userId,
        int ticketCount) {
}
