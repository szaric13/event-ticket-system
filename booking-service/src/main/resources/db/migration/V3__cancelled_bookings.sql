ALTER TABLE bookings
    DROP CONSTRAINT bookings_status_check,
    ADD CONSTRAINT bookings_status_check
        CHECK (status IN ('RESERVING', 'PENDING', 'CONFIRMED', 'CANCELLED', 'EXPIRED', 'REJECTED', 'FAILED'));
