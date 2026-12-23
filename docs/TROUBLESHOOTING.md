# Troubleshooting

Start with the health of each container, then follow one request through all services by its correlation ID:

```bash
docker compose ps
```
```bash
docker compose logs --no-log-prefix | grep <correlation-id>
```

## The stack does not start

| Symptom | Cause and fix |
|---|---|
| `port is already allocated` | Another program uses 5433–5435, 5672, 6379, 8081–8083 or 15672. Stop it |
| A service exits with `internal-token must be at least 32 characters` | `INTERNAL_TOKEN` in `.env` is too short |
| A service exits naming a missing `JwtDecoder` bean | Neither a JWT secret nor an issuer is configured |
| Flyway reports a checksum mismatch | A released migration was edited. Restore it, and put the change in a new one |
| You want a clean start | `docker compose down -v` deletes all local data |

## Requests fail

| Symptom | Cause and fix |
|---|---|
| `401` | The token is missing, expired after an hour, or signed with another secret. Create a new one |
| `403` on `POST /events` | The token lacks the scope: `scripts/dev-token.sh admin events:write` |
| `503 INVENTORY_UNAVAILABLE` | Inventory is down or slow, or the internal tokens differ. Check for `Inventory call` in Booking's log |
| `409 SOLD_OUT` with tickets visible | Redis reads too low. It corrects itself within 60 seconds |

## Expired tickets do not return to sale

Follow the chain and find where it stops:

1. **Did the booking expire?** `GET /bookings/{id}` should show `EXPIRED` within 5 seconds of `expiresAt`.
2. **Was the event published?** A `outbox_pending` value that stays above zero at
   http://localhost:8081/actuator/prometheus means it was not. Look for `Outbox` in Booking's log.
3. **Was it processed?** Look for `Released` in Inventory's log, then in the dead-letter queue.

## Messages in a dead-letter queue

Open the queue in the [RabbitMQ console](http://localhost:15672) and use *Get messages* with requeue enabled. The
service's log shows why it failed. Fix the cause first, then use *Move messages* to send them back to the original
queue. Handling a message twice is harmless.

## Tests

| Symptom | Cause and fix |
|---|---|
| `Could not find a valid Docker environment` | Docker is not running. `./mvnw test` runs the tests that do not need it |
| `scripts/e2e.sh` waits for an expiry and fails | The stack was started without `BOOKING_HOLD=10s` |
| Terraform: `text file busy` | Two `terraform init` runs shared a plugin cache. Run them one after the other |
