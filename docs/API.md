# API

Interactive documentation runs at `/swagger-ui.html` on each service. This page covers what a schema cannot
say.

## Booking (port 8081)

All endpoints need a bearer token. Users see only their own bookings.

| Request | Purpose | Success |
|---|---|---|
| `POST /bookings` | Hold tickets | `200` with the booking, `PENDING` |
| `GET /bookings?page=0&size=20` | List your bookings, newest first. At most 100 per page | `200` |
| `GET /bookings/{id}` | Read a booking | `200` |
| `POST /bookings/{id}/confirm` | Confirm before `expiresAt`. Safe to repeat | `200`, `CONFIRMED` |
| `POST /bookings/{id}/cancel` | Give up a `PENDING` booking. Safe to repeat | `200`, `CANCELLED` |

`POST /bookings` takes `{"eventId": 1, "ticketCount": 2}`, with 1 to 10 tickets, and requires an
**`Idempotency-Key`** header of up to 64 characters. Generate one per purchase and reuse it for every retry of
that purchase.

| Response | What the client should do |
|---|---|
| `503 INVENTORY_UNAVAILABLE`, or no response | Retry with the **same** key |
| `409 SOLD_OUT`, `404 EVENT_NOT_FOUND` | Stop. This is the final answer for this key |
| `409 BOOKING_FAILED` | Start again with a **new** key |
| `422 IDEMPOTENCY_KEY_REUSED` | Fix the client: the key was used for a different request |

A repeated request returns the booking as it is now, which may be `CONFIRMED`, `CANCELLED` or `EXPIRED`.

## Inventory (port 8083)

| Request | Access | Notes |
|---|---|---|
| `GET /events?page=0&size=50` | Public | At most 100 per page |
| `GET /events/{id}` | Public | Includes `availableTickets` |
| `POST /events` | Scope `events:write` | `201`. An `id` in the body is ignored |
| `PUT /internal/reservations/{id}` | Services only | `204`. Needs `X-Internal-Token` |

## Errors

Every error uses [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details. Rely on `code`; the text
may change.

```json
{
  "status": 400,
  "title": "Bad Request",
  "detail": "The request is not valid",
  "code": "VALIDATION_FAILED",
  "fields": { "ticketCount": "must be greater than or equal to 1" }
}
```

`401` and `403` responses have no body.

## Correlation IDs

Send `X-Correlation-Id` (letters, digits and hyphens, up to 64) or receive a generated one in the response. It
appears on every log line and travels with the resulting events.

## Events

Published to the topic exchange `booking.events`, as JSON, at least once and in no guaranteed order.

| Routing key | Meaning | Consumed by |
|---|---|---|
| `booking.confirmed` | The customer confirmed | Notification |
| `booking.cancelled` | The customer gave up the hold | Inventory |
| `booking.expired` | The hold ran out | Notification, Inventory |
| `booking.failed` | Refused or abandoned; release any hold | Inventory |

```json
{
  "id": "4b0f0f3e-7c1e-4a55-9a43-1f6f0c1f5b11",
  "type": "booking.expired",
  "occurredAt": "2026-12-23T13:09:24.950Z",
  "bookingId": 103,
  "reservationId": "d8a5e6a1-52d5-4b76-8c53-0e4a3b7e9a10",
  "eventId": 3,
  "userId": "bob",
  "ticketCount": 4
}
```

Consumers must ignore fields they do not know and use `id` to recognise duplicates.
