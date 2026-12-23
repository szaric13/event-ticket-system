ALTER TABLE bookings DROP CONSTRAINT IF EXISTS bookings_status_check;

ALTER TABLE bookings
    -- User ids now come from the identity provider, which issues strings.
    ALTER COLUMN user_id TYPE VARCHAR(64) USING user_id::text,
    ALTER COLUMN status TYPE VARCHAR(16),
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING coalesce(created_at, now()::timestamp) AT TIME ZONE 'UTC',
    ALTER COLUMN updated_at TYPE TIMESTAMPTZ USING updated_at AT TIME ZONE 'UTC',
    ADD COLUMN reservation_id UUID NOT NULL DEFAULT gen_random_uuid(),
    ADD COLUMN idempotency_key VARCHAR(64),
    ADD COLUMN expires_at TIMESTAMPTZ,
    ADD COLUMN rejection_code VARCHAR(64),
    ADD COLUMN correlation_id VARCHAR(64);

UPDATE bookings
SET idempotency_key = 'legacy-' || id,
    expires_at      = created_at + INTERVAL '15 minutes',
    updated_at      = coalesce(updated_at, created_at);

ALTER TABLE bookings
    ALTER COLUMN user_id SET NOT NULL,
    ALTER COLUMN event_id SET NOT NULL,
    ALTER COLUMN status SET NOT NULL,
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL,
    ALTER COLUMN reservation_id DROP DEFAULT,
    ALTER COLUMN idempotency_key SET NOT NULL,
    ALTER COLUMN expires_at SET NOT NULL,
    ADD CONSTRAINT bookings_status_check
        CHECK (status IN ('RESERVING', 'PENDING', 'CONFIRMED', 'EXPIRED', 'REJECTED', 'FAILED')),
    ADD CONSTRAINT bookings_reservation_id_key UNIQUE (reservation_id),
    ADD CONSTRAINT bookings_user_idempotency_key UNIQUE (user_id, idempotency_key);

-- Only open bookings can expire, so the sweep's index stays small however many bookings accumulate.
CREATE INDEX bookings_open_expires_at_idx ON bookings (expires_at) WHERE status IN ('RESERVING', 'PENDING');

-- Events are written in the same transaction as the state change they describe, then relayed to RabbitMQ.
CREATE TABLE outbox_events (
    id             UUID PRIMARY KEY,
    routing_key    VARCHAR(64) NOT NULL,
    payload        TEXT NOT NULL,
    correlation_id VARCHAR(64),
    created_at     TIMESTAMPTZ NOT NULL,
    published_at   TIMESTAMPTZ
);

CREATE INDEX outbox_events_unpublished_idx ON outbox_events (created_at) WHERE published_at IS NULL;
CREATE INDEX outbox_events_published_at_idx ON outbox_events (published_at) WHERE published_at IS NOT NULL;
