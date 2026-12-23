package com.example.booking_service.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Ends bookings whose deadline has passed. The deadline lives in the database, so a restart delays an
 * expiry but cannot lose it.
 */
@Component
class ExpirySweeper {

    private static final int BATCH = 100;

    private final BookingLifecycle lifecycle;

    ExpirySweeper(BookingLifecycle lifecycle) {
        this.lifecycle = lifecycle;
    }

    @Scheduled(fixedDelayString = "${ticketvault.booking.sweep-interval}")
    void sweep() {
        int ended;
        do {
            ended = lifecycle.endOverdue(BATCH);
        } while (ended == BATCH);
    }
}
