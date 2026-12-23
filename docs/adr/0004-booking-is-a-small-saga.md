# 4. Treat a booking as a small saga with idempotent steps

**Context.** A booking spans two databases. Inventory was called first and the booking saved afterwards, so a
crash or timeout in between held tickets that no record mentioned.

**Decision.** Booking saves a `RESERVING` row with a random `reservationId` before calling Inventory.

| Inventory answers | Booking becomes | Afterwards |
|---|---|---|
| Held | `PENDING` | 15 minutes to confirm |
| Refused | `REJECTED` | Publishes a release |
| Nothing, or an error | stays `RESERVING` | The client may retry with the same key. After 2 minutes: `FAILED`, and publishes a release |

A timeout does not mean "no". It means "unknown", and it is never treated as a refusal. The same goes for a
404 that does not carry Inventory's error code, since a proxy may have sent it.

Both steps can be repeated safely because the `reservationId` identifies them. Two cases need care:

- **A release can overtake its reservation**, if a slow request finishes after Booking gave up. Release
  therefore records a marker that makes the late reservation fail.
- **A refusal answers one attempt only.** A concurrent duplicate may have been given the tickets, so a
  rejected booking publishes a release too.

**Costs.** More states than a plain insert, and a client may see `503` and have to retry.

**Alternatives.** *Two-phase commit:* couples the availability of both databases. *A saga framework:* there are
two steps and one compensation; a status column expresses that more clearly.
