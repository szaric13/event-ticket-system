# 1. PostgreSQL decides who gets a ticket; Redis filters

**Context.** Tickets were counted only in Redis. A Lua script made the decrement atomic, but losing Redis
lost the record of what was sold, and nothing linked a decrement to a booking.

**Decision.** PostgreSQL holds a row per reservation and a `reserved` counter per event. One statement
checks and takes tickets:

```sql
UPDATE events SET reserved = reserved + :n WHERE id = :id AND reserved + :n <= capacity
```

PostgreSQL locks the row, and a transaction that waited for the lock evaluates the `WHERE` clause again
against the new value. No row updated means sold out. A `CHECK` constraint guards against future mistakes
in code.

Redis keeps its Lua script, as a gate in front. In a sell-out, most requests are for tickets that are gone.
Redis turns them away without making each one queue for the same row lock. The counter expires after 60
seconds and is reloaded from PostgreSQL, so an error in it cannot last.

If the gate fails:

| Counter is | Effect |
|---|---|
| Too high | PostgreSQL refuses. No oversell |
| Too low | Some requests are refused wrongly for up to 60 s |
| Unavailable | Requests go straight to PostgreSQL |

**Costs.** Purchases for one event are serialised on one row, which limits how fast a single event can
sell. If that became the bottleneck, the next step would be to split an event's capacity over several
rows. Different events do not affect each other.

**Alternatives.** *Redis as the authority, with persistence:* even with an append-only file, a failover can
lose acknowledged writes. *PostgreSQL alone:* correct and simpler, and the right choice without on-sale
rushes. The gate exists for load, not correctness.
