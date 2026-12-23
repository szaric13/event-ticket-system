package com.example.notification_service.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long bookingId;

    private String userId;

    private String type;

    private String message;

    private Instant timestamp;

    /** Unique, so the database refuses a second notification for the same event. */
    private UUID sourceEventId;

    protected Notification() {
    }

    public Notification(UUID sourceEventId, Long bookingId, String userId, String type, String message,
                        Instant timestamp) {
        this.sourceEventId = sourceEventId;
        this.bookingId = bookingId;
        this.userId = userId;
        this.type = type;
        this.message = message;
        this.timestamp = timestamp;
    }

    public Long getBookingId() {
        return bookingId;
    }

    public String getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }
}
