ALTER TABLE notifications
    ALTER COLUMN timestamp TYPE TIMESTAMPTZ USING timestamp AT TIME ZONE 'UTC',
    ADD COLUMN user_id VARCHAR(64),
    -- The event that caused this notification. NULL for rows written before events had ids.
    ADD COLUMN source_event_id UUID,
    ADD CONSTRAINT notifications_source_event_id_key UNIQUE (source_event_id);

CREATE INDEX notifications_booking_id_idx ON notifications (booking_id);
