package com.example.booking_service.outbox;

import com.example.booking_service.config.CorrelationIdFilter;
import com.example.booking_service.model.Booking;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;

/** Records events in the caller's transaction, so an event exists if and only if its state change does. */
@Component
public class Outbox {

    public static final String BOOKING_CONFIRMED = "booking.confirmed";
    public static final String BOOKING_CANCELLED = "booking.cancelled";
    public static final String BOOKING_EXPIRED = "booking.expired";
    /** The booking never came to hold tickets as far as we know; Inventory must release them if it did. */
    public static final String BOOKING_FAILED = "booking.failed";

    private final OutboxRepository events;
    private final JsonMapper json;

    public Outbox(OutboxRepository events, JsonMapper json) {
        this.events = events;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String type, Booking booking, Instant now) {
        UUID id = UUID.randomUUID();
        BookingEvent event = new BookingEvent(id, type, now, booking.getId(), booking.getReservationId(),
                booking.getEventId(), booking.getUserId(), booking.getTicketCount());
        // Scheduled work has no request, so fall back to the request that created the booking.
        String current = MDC.get(CorrelationIdFilter.MDC_KEY);
        String correlationId = current != null ? current : booking.getCorrelationId();
        events.save(new OutboxEvent(id, type, json.writeValueAsString(event), correlationId, now));
    }
}
