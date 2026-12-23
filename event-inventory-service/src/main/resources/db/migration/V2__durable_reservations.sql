ALTER TABLE events
    ADD COLUMN reserved INTEGER NOT NULL DEFAULT 0,
    -- Last line of defence: no code path can commit an oversold event.
    ADD CONSTRAINT events_reserved_within_capacity CHECK (reserved >= 0 AND reserved <= capacity);

-- One row per hold. The caller chooses the id, which is what makes reserve and release idempotent.
CREATE TABLE reservations (
    id          UUID PRIMARY KEY,
    event_id    BIGINT NOT NULL REFERENCES events (id),
    -- 0 marks a hold that was released before it was ever made; see ReservationLedger.release.
    quantity    INTEGER NOT NULL CHECK (quantity >= 0),
    status      VARCHAR(16) NOT NULL CHECK (status IN ('HELD', 'RELEASED')),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    released_at TIMESTAMPTZ
);

CREATE INDEX reservations_event_id_idx ON reservations (event_id);
