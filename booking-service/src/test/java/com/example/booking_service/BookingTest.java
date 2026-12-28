package com.example.booking_service;

import com.example.booking_service.model.Booking;
import com.example.booking_service.model.BookingStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** The state machine on its own. */
class BookingTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private static final Instant DEADLINE = NOW.plusSeconds(120);
    private static final Instant HOLD_UNTIL = NOW.plusSeconds(900);

    private final Booking booking = new Booking("alice", "key", 1L, 2, null, NOW, DEADLINE);

    @Test
    void canBeConfirmedUntilJustBeforeItExpires() {
        booking.ticketsHeld(NOW, HOLD_UNTIL);

        assertThat(booking.lapse(HOLD_UNTIL.minusMillis(1))).isFalse();
        assertThat(booking.confirm(HOLD_UNTIL.minusMillis(1))).isTrue();
        assertThat(booking.lapse(HOLD_UNTIL)).isFalse();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void cannotBeConfirmedFromTheMomentItExpires() {
        booking.ticketsHeld(NOW, HOLD_UNTIL);

        assertThat(booking.confirm(HOLD_UNTIL)).isFalse();
        assertThat(booking.lapse(HOLD_UNTIL)).isTrue();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.EXPIRED);
    }

    @Test
    void cannotBeConfirmedWithoutTickets() {
        assertThat(booking.confirm(NOW)).isFalse();
    }

    @Test
    void onlyAHoldCanBeCancelled() {
        assertThat(booking.cancel(NOW)).isFalse();

        booking.ticketsHeld(NOW, HOLD_UNTIL);
        assertThat(booking.cancel(NOW)).isTrue();
        assertThat(booking.confirm(NOW)).isFalse();
        assertThat(booking.lapse(HOLD_UNTIL)).isFalse();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void ignoresALateAnswerAfterBeingAbandoned() {
        assertThat(booking.lapse(DEADLINE)).isTrue();

        assertThat(booking.ticketsHeld(DEADLINE, HOLD_UNTIL)).isFalse();
        assertThat(booking.reject("SOLD_OUT", DEADLINE)).isFalse();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.FAILED);
    }
}
