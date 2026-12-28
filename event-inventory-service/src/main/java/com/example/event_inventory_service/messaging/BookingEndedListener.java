package com.example.event_inventory_service.messaging;

import com.example.event_inventory_service.config.CorrelationIdFilter;
import com.example.event_inventory_service.config.RabbitConfig;
import com.example.event_inventory_service.service.ReservationService;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

import java.util.UUID;

/** Returns tickets to sale when a booking expires, fails or is cancelled. Safe to receive the same event repeatedly. */
@Component
public class BookingEndedListener {

    /** The part of the event this service needs; unknown fields are ignored. */
    public record BookingEnded(UUID reservationId, Long eventId) {
    }

    private final ReservationService reservationService;

    public BookingEndedListener(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @RabbitListener(queues = RabbitConfig.RELEASE_QUEUE)
    void onBookingEnded(BookingEnded event,
                        @Header(name = CorrelationIdFilter.HEADER, required = false) String correlationId) {
        Assert.notNull(event.reservationId(), "reservationId is missing");
        Assert.notNull(event.eventId(), "eventId is missing");
        try (MDC.MDCCloseable ignored = MDC.putCloseable(CorrelationIdFilter.MDC_KEY, correlationId)) {
            reservationService.release(event.reservationId(), event.eventId());
        }
    }
}
