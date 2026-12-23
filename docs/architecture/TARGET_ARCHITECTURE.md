# Target architecture

The reasoning behind individual choices is in the [decision records](../adr/README.md).

## Principles

1. **PostgreSQL decides; Redis accelerates.** Losing Redis must never cause an oversell.
2. **Every cross-service operation carries an identity**, so it can be retried and reversed safely.
3. **State changes are atomic**: a conditional write, or a check made while holding the row lock.
4. **Assume at-least-once delivery** and make every receiver idempotent.
5. **Remove a moving part before adding one.**

## Services

```mermaid
flowchart LR
    client([Client])
    subgraph Booking
        B[Booking service] --> BDB[(booking_db<br/>bookings + outbox)]
    end
    subgraph Inventory
        I[Inventory service] --> IDB[(event_db<br/>events + reservations)]
        I -. admission gate .-> R[(Redis)]
    end
    subgraph Notification
        N[Notification service] --> NDB[(notification_db)]
    end
    client -->|JWT| B
    client -->|JWT for writes| I
    B -->|"reserve (reservationId)"| I
    B -->|outbox relay| X{{booking.events}}
    X -->|expired, failed| I
    X -->|confirmed, expired| N
```

| | Before | After |
|---|---|---|
| Source of truth for availability | Redis counter | `events.reserved`, guarded by a conditional `UPDATE` and a `CHECK` |
| Redis | Counter + TTL + pub/sub, shared by two services | A rebuildable admission counter, private to Inventory |
| Returning tickets | Booking increments Inventory's key | Inventory consumes an event and releases by `reservationId` |
| Expiry | Keyspace notification | `expires_at` column and a `SKIP LOCKED` sweep |
| Publishing | `convertAndSend` after commit | Transactional outbox with publisher confirms |
| Identity | `userId` query parameter | JWT subject, with ownership checks |

## Booking lifecycle

```mermaid
stateDiagram-v2
    [*] --> RESERVING: row committed before calling Inventory
    RESERVING --> PENDING: tickets held
    RESERVING --> REJECTED: sold out or unknown event
    RESERVING --> FAILED: outcome still unknown at the deadline
    PENDING --> CONFIRMED: confirmed before expires_at
    PENDING --> EXPIRED: expires_at passed
    CONFIRMED --> [*]
    EXPIRED --> [*]
    REJECTED --> [*]
    FAILED --> [*]
```

`FAILED`, `REJECTED` and `EXPIRED` all publish an event that makes Inventory release any hold. A refusal
needs this too, because a concurrent retry with the same reservation ID may have succeeded. `CONFIRMED` and
`EXPIRED` also notify the user.

## Which patterns are justified

| Pattern | Decision | Why |
|---|---|---|
| Transactional outbox | **Adopt** | Expiry events return tickets. Losing one loses inventory. |
| Saga | **Adopt, minimal** | Reserve → confirm or compensate is a saga already. A status column and a sweep are enough; an orchestration framework is not needed. |
| Idempotency keys | **Adopt** | Retrying a booking request must not hold tickets twice. |
| Dead-letter queues | **Adopt** | A poison message must neither block a queue nor disappear. |
| Timeouts and one retry | **Adopt** | Safe because `reserve` is idempotent. |
| Circuit breaker | **Defer** | There is one downstream call, already bounded by short timeouts. |
| Distributed tracing | **Defer** | Correlation IDs cover three services and two hops. |
| API gateway, Kubernetes, CQRS, event sourcing | **Reject** | No current requirement they would solve. |

## AWS

ECS Fargate services in private subnets behind an ALB, with RDS, ElastiCache and Amazon MQ in isolated
subnets. See [the AWS guide](../aws/ARCHITECTURE.md). Nothing has been deployed: the configuration is
validated offline only.

## Known limits, on purpose

- One hot event serialises on one row in PostgreSQL. Redis turns away requests that cannot succeed, so
  only plausible ones reach that row.
- There is no payment step. `confirm` stands in for a payment callback.
- Notifications are recorded, not emailed.
