# Database

Each service owns one PostgreSQL database and is its only user. IDs that cross a boundary, such as
`bookings.event_id`, have no foreign key: the other table is in another database.

```mermaid
erDiagram
    events ||--o{ reservations : "held by"
    events {
        bigint id PK
        varchar name
        int capacity
        int reserved "0 <= reserved <= capacity"
    }
    reservations {
        uuid id PK "chosen by Booking"
        bigint event_id FK
        int quantity
        varchar status "HELD or RELEASED"
    }
    bookings {
        bigint id PK
        varchar user_id "unique with idempotency_key"
        varchar idempotency_key
        uuid reservation_id UK
        varchar status
        timestamptz expires_at
    }
    outbox_events {
        uuid id PK
        varchar routing_key
        text payload
        timestamptz published_at "null until confirmed"
    }
    notifications {
        bigint id PK
        bigint booking_id
        varchar type
        uuid source_event_id UK "outbox_events.id"
    }
    bookings ||..o| outbox_events : "same transaction"
    bookings ||..o| reservations : "reservation_id, across services"
    outbox_events ||..o| notifications : "event id, across services"
```

## Why these constraints and indexes

| | Purpose |
|---|---|
| `CHECK (reserved <= capacity)` | No code path can commit an oversold event |
| `UNIQUE (user_id, idempotency_key)` | Decides which of two simultaneous requests creates the booking |
| `UNIQUE (source_event_id)` | One notification per event, even when two consumers race |
| Index on `expires_at` where the booking is open | The sweep never scans finished bookings |
| Index on `created_at` where unpublished | The relay never scans published events |

## Migrations

Flyway runs at startup. When several instances start together, one migrates and the others wait. Hibernate only
validates that the entities match (`ddl-auto=validate`).

`V1` reproduces the schema that Hibernate used to generate. An existing database is marked as version 1 and
continues from `V2`; an empty one runs both. A test in each service upgrades an old schema with data in it.

Never edit a migration that has been released; add a new one. While a rolling deployment is in progress, old
code runs against the new schema, so remove a column only after the release that stops using it.
