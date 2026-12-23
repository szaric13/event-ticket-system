# 2. Expire bookings with a database sweep, not Redis TTL

**Context.** Expiry relied on Redis keyspace notifications. Redis sends them once, to whoever is listening.
With two Booking instances, both returned the tickets: 20 expired tickets became 37. With none running, the
tickets were never returned.

**Decision.** Each booking stores `expires_at`. Every instance looks for overdue bookings every 5 seconds:

```sql
SELECT * FROM bookings WHERE status IN ('RESERVING', 'PENDING') AND expires_at <= :now
ORDER BY expires_at LIMIT 100 FOR UPDATE SKIP LOCKED
```

`SKIP LOCKED` makes each instance pass over rows another is working on, so no leader is needed. The state
change and its event commit together. Confirming locks the same row, so confirm and expiry cannot both win.

**Costs.** Tickets return up to 5 seconds late, which does not matter for a 15-minute hold. A query runs
every 5 seconds, on a partial index that contains only open bookings.

**Consequences.** Booking no longer needs Redis at all, and `confirm` checks `expires_at` itself, so a late
sweep never lets an expired booking through.

**Alternatives.** *TTL plus a sweep as backup:* the sweep is needed either way, so TTL would add a second
path for a few seconds' gain. *RabbitMQ delayed messages:* a deadline in the booking row can be queried,
changed and tested; one in a queue cannot.
