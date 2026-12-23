# Hosted demo on Render

`render.yaml` describes the three services on Render's free plan. PostgreSQL is on Neon and RabbitMQ on CloudAMQP.
This is a demo, not the production design; that is in [aws/ARCHITECTURE.md](aws/ARCHITECTURE.md).

## Setup

1. Create a RabbitMQ instance and copy its AMQP URL (`amqps://user:password@host/vhost`).
2. Add that URL as `SPRING_RABBITMQ_ADDRESSES` on Inventory's Environment page, with "Save only". Render does not ask
   for it when a Blueprint takes over an existing service. The other two services read it from Inventory.
3. Back up the Neon databases, for example with a branch. The first start migrates their schemas.
4. Apply the Blueprint to the existing services. The internal token and the JWT secret are generated.
5. Carry over the number of tickets already sold: step 3 of [UPGRADING.md](UPGRADING.md).

`SPRING_DATASOURCE_URL`, `_USERNAME` and `_PASSWORD` stay in the dashboard. The demo runs without Redis, so PostgreSQL
handles every request. To add one, change the Redis entries in `render.yaml` and set `SPRING_DATA_REDIS_PORT` and
`_PASSWORD` on Inventory.

After the first deployment, Render deploys a commit only once its CI checks pass.

## Using Swagger

- Inventory: <https://event-inventory-service.onrender.com/swagger-ui.html>
- Booking: <https://booking-service-4f5b.onrender.com/swagger-ui.html>

`GET /events` is open. For the rest, copy `TICKETVAULT_JWTHMACSECRET` from Inventory's Environment page, create a
token, and paste it under **Authorize**:

```bash
JWT_HMAC_SECRET='<secret>' scripts/dev-token.sh admin events:write
```

Anyone with that secret can create tokens for any user, so share tokens, which last an hour, and never the secret.

## Limits of the free plan

- Idle services sleep, and the first request then waits for a start that takes minutes. Open Inventory before you
  create a booking. Otherwise the booking stays `RESERVING` until Inventory answers, for up to 10 minutes.
- A sleeping service processes nothing: bookings expire and notifications appear once their service is awake.
- Without RabbitMQ, booking works, but tickets from expired bookings are not returned and nothing is notified.
  Events wait in the outbox and are sent when the broker is back.
