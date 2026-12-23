# Current state: repository audit

Audit of `main` at commit `9914330`. This is a snapshot of the system **before** the rework and is
kept as a record; [TARGET_ARCHITECTURE.md](TARGET_ARCHITECTURE.md) describes where it went.

Findings marked **Reproduced** were observed by running the original jars against real PostgreSQL,
Redis and RabbitMQ containers. The others come from reading the code and configuration.

## What existed

| Service | Port | Owns | Talks to |
|---|---|---|---|
| Inventory (`event-inventory-service`) | 8083 | `event_db.events`, Redis `event:{id}:tickets` | – |
| Booking (`booking-service`) | 8081 | `booking_db.bookings`, Redis `booking:{id}` (TTL 900 s) | Inventory (REST), **Inventory's Redis key**, RabbitMQ |
| Notification (`notification-service`) | 8082 | `notification_db.notifications` | RabbitMQ |

Java 21, Spring Boot 4.1.0, three Maven modules, Docker Compose, a GitHub Actions workflow, and a
hosted deployment on Render, Neon, Upstash and CloudAMQP.

**Worth keeping:** the three-service split, database per service, the atomic Lua check-and-decrement,
asynchronous notification, and multi-stage Docker builds. None of these needed a rewrite.

## Findings

### Critical: tickets can be oversold or lost

| # | Finding | Evidence |
|---|---|---|
| C1 | **Expired holds are returned once per running Booking instance.** Redis pub/sub broadcasts the expiry to every subscriber, and each does an unlocked read → check → `INCRBY`. | **Reproduced:** 2 instances, 20 expired one-ticket holds → counter rose by **37**, not 20 |
| C2 | **A negative quantity creates tickets.** `DECRBY key -50` is an increment, and nothing validates the input. | **Reproduced:** capacity 10, reserve −50 → 60 left; reserving 55 then succeeded |
| C3 | **`POST /events` with an `id` overwrites an existing event** and resets its live ticket counter. The JPA entity is the request body, so `save()` becomes a merge. | **Reproduced:** event 1 renamed, availability reset to 99999 |
| C4 | **Expiry is lost if Booking is not listening** at the instant the key expires. Keyspace notifications are fire-and-forget; there is no sweep. | **Reproduced:** booking still `PENDING` after restart, tickets never returned |
| C5 | **Redis is the only record of what is sold.** Losing it leaves nothing to rebuild from, and `GET /events` falls back to showing *full capacity*. | Code |
| C6 | **Reservations leak.** Tickets are taken in Inventory before the booking row exists. A crash, timeout or failed insert in between loses them, and no identifier links a decrement to a booking. | Code |
| C7 | **Confirm races expiry.** `confirmBooking` checks a Redis key and then writes the row unconditionally; the listener can expire the booking in between. | Code |

### High

| # | Finding |
|---|---|
| H1 | **The Inventory URL is hard-coded to the hosted deployment** (`https://event-inventory-service.onrender.com`). A local `docker compose up` sends bookings to the public instance. Booking creation returned 500 in the audit environment, which cannot reach that host. |
| H2 | **No authentication or authorisation.** `userId` is a query parameter, and anyone can confirm any booking by guessing its sequential id. |
| H3 | **Dual write.** The database commit and `convertAndSend` are independent; a crash or broker outage between them loses the event. No publisher confirms, no outbox. |
| H4 | **`POST /bookings` is not idempotent.** A client retry after a timeout reserves a second set of tickets. |
| H5 | **Consumers have no dead-letter path.** A failing message is requeued immediately and forever. Duplicate deliveries create duplicate notifications. |
| H6 | **Booking writes Inventory's Redis key directly**, so the service boundary exists on paper only. |
| H7 | **No HTTP timeouts.** `new RestTemplate()` waits indefinitely; a stalled Inventory exhausts Booking's threads. |

### Medium

| # | Finding |
|---|---|
| M1 | Every error is a 500, including "not found" and missing fields (**reproduced**). Failures are bare `RuntimeException`s, with some messages in Serbian and some in English. |
| M2 | `ddl-auto=update` runs in production: no schema history, no review, no constraints, no indexes. |
| M3 | CI runs Booking's tests only. Inventory and Notification are never built, and neither are the Docker images. |
| M4 | The expiration test publishes a *fake* key event, so it never exercises Redis TTL. No test covers concurrency, the Lua script or a consumer. |
| M5 | No Actuator, metrics, structured logs or correlation IDs; logging is `System.out.println`. |
| M6 | Containers run as root with no health checks, and services start before their databases are ready. |
| M7 | A CloudAMQP virtual host name is committed in `application-prod.properties`. No passwords were found in history apart from local development defaults. |
| M8 | springdoc 2.8 targets Spring Boot 3; the project is on Boot 4. |
| M9 | Unused dependencies: reactive Redis, Redis in Notification, Testcontainers in Booking (declared, never used). |
| M10 | A JVM crash recording (`hs_err_pid31704.jfr`) is committed. It holds a local Windows user name and JVM settings, no credentials. |

### README claims that did not hold

| Claim | Reality |
|---|---|
| "No overselling" | Broken by C1, C2 and C3 |
| "Reliable messaging" | H3, H5 |
| "No scheduled jobs or polling are required" | True, and the direct cause of C4 |
| "Spring Validation" | Not a dependency |
| CI "Prepare deployment" | No such step |

## Root causes

Most of the critical findings share three causes:

1. **No durable identity for a reservation.** An anonymous decrement cannot be retried, reversed exactly
   once, or audited.
2. **Check-then-act across systems**, where a conditional write in one system would do.
3. **Treating at-most-once signals** (pub/sub, a bare publish) as though delivery were guaranteed.
