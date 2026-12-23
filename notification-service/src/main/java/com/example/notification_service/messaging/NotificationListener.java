package com.example.notification_service.messaging;

import com.example.notification_service.config.RabbitConfig;
import com.example.notification_service.model.Notification;
import com.example.notification_service.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

import java.time.Instant;
import java.util.UUID;

/**
 * Records one notification per booking event. Delivery is at least once, so repeats are expected.
 *
 * <p>If two copies are handled at the same moment, both can pass the check below; the unique constraint
 * then fails one of them, and its retry finds the existing row and succeeds.
 */
@Component
public class NotificationListener {

    /** The part of the event this service needs; unknown fields are ignored. */
    public record BookingEvent(UUID id, String type, Long bookingId, String userId) {
    }

    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);

    private final NotificationRepository notifications;

    public NotificationListener(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @RabbitListener(queues = RabbitConfig.QUEUE)
    void onBookingEvent(BookingEvent event,
                        @Header(name = "X-Correlation-Id", required = false) String correlationId) {
        Assert.notNull(event.id(), "id is missing");
        Assert.notNull(event.type(), "type is missing");
        Assert.notNull(event.bookingId(), "bookingId is missing");
        try (MDC.MDCCloseable ignored = MDC.putCloseable("correlationId", correlationId)) {
            if (notifications.existsBySourceEventId(event.id())) {
                log.info("Event {} was already handled", event.id());
                return;
            }
            notifications.save(toNotification(event));
            log.info("Recorded {} notification for booking {}", event.type(), event.bookingId());
        }
    }

    private static Notification toNotification(BookingEvent event) {
        return switch (event.type()) {
            case "booking.confirmed" -> notification(event, "CONFIRMED",
                    "Booking " + event.bookingId() + " is confirmed.");
            case "booking.expired" -> notification(event, "EXPIRED",
                    "Booking " + event.bookingId() + " expired and its tickets were released.");
            default -> throw new IllegalArgumentException("Unknown event type " + event.type());
        };
    }

    private static Notification notification(BookingEvent event, String type, String message) {
        return new Notification(event.id(), event.bookingId(), event.userId(), type, message, Instant.now());
    }
}
