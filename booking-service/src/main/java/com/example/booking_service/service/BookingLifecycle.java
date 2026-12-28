package com.example.booking_service.service;

import com.example.booking_service.config.CorrelationIdFilter;
import com.example.booking_service.error.DomainException;
import com.example.booking_service.model.Booking;
import com.example.booking_service.model.BookingStatus;
import com.example.booking_service.outbox.Outbox;
import com.example.booking_service.repository.BookingRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * The transactional steps of a booking. Each method is one short transaction that locks the booking,
 * changes its state and records the resulting event. None of them makes a network call.
 */
@Component
public class BookingLifecycle {

    private static final Logger log = LoggerFactory.getLogger(BookingLifecycle.class);

    private final BookingRepository bookings;
    private final Outbox outbox;
    private final MeterRegistry metrics;
    private final Duration hold;
    private final Duration reserveDeadline;

    public BookingLifecycle(BookingRepository bookings, Outbox outbox, MeterRegistry metrics,
                            @Value("${ticketvault.booking.hold}") Duration hold,
                            @Value("${ticketvault.booking.reserve-deadline}") Duration reserveDeadline) {
        this.bookings = bookings;
        this.outbox = outbox;
        this.metrics = metrics;
        this.hold = hold;
        this.reserveDeadline = reserveDeadline;
    }

    @Transactional
    public Booking begin(String userId, String idempotencyKey, Long eventId, int ticketCount) {
        Instant now = now();
        return bookings.saveAndFlush(new Booking(userId, idempotencyKey, eventId, ticketCount,
                MDC.get(CorrelationIdFilter.MDC_KEY), now, now.plus(reserveDeadline)));
    }

    /** Returns the booking as it stands; a concurrent retry or the sweep may have moved it already. */
    @Transactional
    public Booking ticketsHeld(Long id) {
        Booking booking = lock(id);
        Instant now = now();
        if (booking.ticketsHeld(now, now.plus(hold))) {
            record(booking);
        }
        return booking;
    }

    /**
     * Publishes a release even though Inventory refused. The refusal answers one attempt only: a concurrent
     * retry with the same reservation id may have been given the tickets.
     */
    @Transactional
    public Booking reject(Long id, String code) {
        Booking booking = lock(id);
        Instant now = now();
        if (booking.reject(code, now)) {
            outbox.append(Outbox.BOOKING_FAILED, booking, now);
            record(booking);
        }
        return booking;
    }

    /** Confirming twice is not an error: the client may be retrying after a lost response. */
    @Transactional
    public Booking confirm(Long id, String userId) {
        Booking booking = lockOwned(id, userId);
        Instant now = now();
        if (booking.confirm(now)) {
            outbox.append(Outbox.BOOKING_CONFIRMED, booking, now);
            record(booking);
        } else if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw DomainException.notConfirmable();
        }
        return booking;
    }

    /** Cancelling twice is not an error either. The sweep and confirm take the same lock, so only one of them wins. */
    @Transactional
    public Booking cancel(Long id, String userId) {
        Booking booking = lockOwned(id, userId);
        Instant now = now();
        if (booking.cancel(now)) {
            outbox.append(Outbox.BOOKING_CANCELLED, booking, now);
            record(booking);
        } else if (booking.getStatus() != BookingStatus.CANCELLED) {
            throw DomainException.notCancellable();
        }
        return booking;
    }

    /** @return how many bookings were ended */
    @Transactional
    public int endOverdue(int limit) {
        Instant now = now();
        List<Booking> overdue = bookings.lockOverdue(now, limit);
        for (Booking booking : overdue) {
            if (booking.lapse(now)) {
                outbox.append(booking.getStatus() == BookingStatus.EXPIRED
                        ? Outbox.BOOKING_EXPIRED : Outbox.BOOKING_FAILED, booking, now);
                record(booking);
            }
        }
        return overdue.size();
    }

    private Booking lock(Long id) {
        return bookings.lockById(id).orElseThrow(() -> DomainException.bookingNotFound(id));
    }

    private Booking lockOwned(Long id, String userId) {
        return bookings.lockById(id)
                .filter(b -> b.getUserId().equals(userId))
                .orElseThrow(() -> DomainException.bookingNotFound(id));
    }

    private void record(Booking booking) {
        metrics.counter("bookings.transitions", "status", booking.getStatus().name()).increment();
        log.info("Booking {} is now {}", booking.getId(), booking.getStatus());
    }

    /** PostgreSQL stores microseconds; truncating keeps the first response equal to later ones. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }
}
