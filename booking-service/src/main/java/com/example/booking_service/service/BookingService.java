package com.example.booking_service.service;

import com.example.booking_service.error.DomainException;
import com.example.booking_service.inventory.InventoryClient;
import com.example.booking_service.model.Booking;
import com.example.booking_service.model.BookingStatus;
import com.example.booking_service.repository.BookingRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Creates a booking across two services without a distributed transaction.
 *
 * <p>The booking is committed before Inventory is called, so there is always a record to recover from. If
 * the outcome stays unknown the booking remains RESERVING: the client can retry with the same key, and
 * after a deadline {@link ExpirySweeper} abandons it and has Inventory release whatever it held.
 */
@Service
public class BookingService {

    private final BookingRepository bookings;
    private final BookingLifecycle lifecycle;
    private final InventoryClient inventory;

    public BookingService(BookingRepository bookings, BookingLifecycle lifecycle, InventoryClient inventory) {
        this.bookings = bookings;
        this.lifecycle = lifecycle;
        this.inventory = inventory;
    }

    // Deliberately not @Transactional: a transaction here would hold a connection during the HTTP call.
    public Booking create(String userId, String idempotencyKey, Long eventId, int ticketCount) {
        Booking booking = bookings.findByUserIdAndIdempotencyKey(userId, idempotencyKey)
                .orElseGet(() -> begin(userId, idempotencyKey, eventId, ticketCount));
        if (!booking.isSameRequest(eventId, ticketCount)) {
            throw DomainException.idempotencyKeyReused();
        }
        if (booking.getStatus() == BookingStatus.RESERVING) {
            booking = reserveTickets(booking);
        }
        return switch (booking.getStatus()) {
            case REJECTED -> throw DomainException.refusedByInventory(booking.getRejectionCode());
            case FAILED -> throw DomainException.bookingFailed();
            default -> booking;
        };
    }

    public Booking get(Long id, String userId) {
        return bookings.findByIdAndUserId(id, userId).orElseThrow(() -> DomainException.bookingNotFound(id));
    }

    /** Newest first. */
    public List<Booking> list(String userId, int page, int size) {
        return bookings.findByUserIdOrderByIdDesc(userId, PageRequest.of(page, size));
    }

    public Booking confirm(Long id, String userId) {
        return lifecycle.confirm(id, userId);
    }

    public Booking cancel(Long id, String userId) {
        return lifecycle.cancel(id, userId);
    }

    private Booking begin(String userId, String idempotencyKey, Long eventId, int ticketCount) {
        try {
            return lifecycle.begin(userId, idempotencyKey, eventId, ticketCount);
        } catch (DataIntegrityViolationException e) {
            // A concurrent request with the same key won the insert; carry on with its booking.
            return bookings.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElseThrow(() -> e);
        }
    }

    private Booking reserveTickets(Booking booking) {
        try {
            inventory.reserve(booking.getReservationId(), booking.getEventId(), booking.getTicketCount());
        } catch (InventoryClient.RefusedException e) {
            return lifecycle.reject(booking.getId(), e.getCode());
        } catch (InventoryClient.UnavailableException e) {
            throw DomainException.inventoryUnavailable();
        }
        return lifecycle.ticketsHeld(booking.getId());
    }
}
