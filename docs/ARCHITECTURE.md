# Architecture

The [README](../README.md#how-it-works) shows how the services connect. This page covers the rules they follow. The
[decision records](adr/README.md) explain why each choice was made and what it costs.

## Principles

1. **PostgreSQL decides; Redis accelerates.** Losing Redis must never cause an oversell.
2. **Every cross-service operation carries an identity**, so it can be retried and reversed safely.
3. **State changes are atomic**: a conditional write, or a check made while holding the row lock.
4. **Assume at-least-once delivery** and make every receiver idempotent.
5. **Remove a moving part before adding one.**

## Services

| Service | Port | Owns | Depends on |
|---|---|---|---|
| Booking | 8081 | `booking_db`: bookings and the outbox | Inventory over HTTP to hold tickets; RabbitMQ to publish |
| Inventory | 8083 | `event_db`: events and reservations | RabbitMQ to learn which tickets to release; Redis, optionally |
| Notification | 8082 | `notification_db`: notifications | RabbitMQ |

No service reads another's database. Each stays ready while Redis or RabbitMQ is down.

## Booking lifecycle

```mermaid
stateDiagram-v2
    [*] --> RESERVING: row committed before calling Inventory
    RESERVING --> PENDING: tickets held
    RESERVING --> REJECTED: sold out or unknown event
    RESERVING --> FAILED: outcome still unknown at the deadline
    PENDING --> CONFIRMED: confirmed before expires_at
    PENDING --> CANCELLED: given up by the customer
    PENDING --> EXPIRED: expires_at passed
    CONFIRMED --> [*]
    CANCELLED --> [*]
    EXPIRED --> [*]
    REJECTED --> [*]
    FAILED --> [*]
```

`CANCELLED`, `EXPIRED`, `REJECTED` and `FAILED` all publish an event that makes Inventory release any hold. A refusal
needs this too, because a concurrent retry with the same reservation ID may have succeeded. `CONFIRMED` and
`EXPIRED` also notify the user.

## Known limit

Purchases for one event are serialised on one row in PostgreSQL. Redis turns away requests that cannot succeed, so only
plausible ones reach that row. [Decision 1](adr/0001-postgresql-decides-redis-filters.md) describes the next step if this
became the bottleneck.
