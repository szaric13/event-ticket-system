package com.example.booking_service.dto;

import com.example.booking_service.model.Booking;
import com.example.booking_service.model.BookingStatus;

import java.time.Instant;

public record BookingResponse(
        Long id,
        Long eventId,
        int ticketCount,
        BookingStatus status,
        Instant expiresAt,
        Instant createdAt) {

    public static BookingResponse from(Booking booking) {
        return new BookingResponse(booking.getId(), booking.getEventId(), booking.getTicketCount(),
                booking.getStatus(), booking.getExpiresAt(), booking.getCreatedAt());
    }
}
