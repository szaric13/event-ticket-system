# Upgrading an existing deployment

For the hosted deployment on Render, or any database created by the original version. Merging to `main` may
trigger a deployment there, so do this first. On Render, [RENDER.md](RENDER.md) replaces steps 1 and 2.

## 1. Set new environment variables

| Service | Variable | Value |
|---|---|---|
| Booking | `TICKETVAULT_INVENTORY_URL` | Inventory's base URL. It is no longer built in |
| Booking, Inventory | `TICKETVAULT_INTERNALTOKEN` | The same random value, at least 32 characters |
| Booking, Inventory | `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUERURI` | Your identity provider |
| All | `SPRING_RABBITMQ_VIRTUALHOST` | Your CloudAMQP virtual host. It is no longer built in |
| Inventory | `SPRING_RABBITMQ_HOST`, `_PORT`, `_USERNAME`, `_PASSWORD` | Inventory now consumes events |

Booking and Notification no longer use Redis.

## 2. Change the build

Docker images now build from the repository root, for example with
`docker build -f booking-service/Dockerfile .`. On Render, set the Docker build context to the root and the
Dockerfile path to the service's.

## 3. Carry over sold tickets

Flyway upgrades the schemas and keeps the data. One thing it cannot know is **how many tickets were already
sold**, because only Redis did. Every event would look unsold.

Stop Booking, let the new Inventory start once so that it migrates, and total the old bookings in `booking_db`:

```sql
SELECT event_id, sum(ticket_count) FROM bookings WHERE status = 'CONFIRMED' GROUP BY event_id;
```

Then, for each event, in `event_db`:

```sql
UPDATE events SET reserved = <sum> WHERE id = <event_id>;
```

If this fails on `events_reserved_within_capacity`, the old version oversold that event. Old `PENDING` bookings
expire on their own.

## 4. Update clients

| Before | Now |
|---|---|
| `POST /bookings?userId=&eventId=&ticketCount=` | JSON body, `Idempotency-Key` header, bearer token |
| `POST /events` without authentication | Scope `events:write` |
| `POST /events/{id}/reserve` | Removed. Use `POST /bookings` |
| `400` for sold out | `409` with `code: SOLD_OUT` |
| `GET /redis-ping` | Removed. Use `/actuator/health` |

## 5. Clean up

Delete the old RabbitMQ queues `booking.confirmed` and `booking.expired`, the exchange `booking.exchange`, and the
Redis keys `event:*:tickets` and `booking:*`.
