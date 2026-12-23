# 3. Publish events through a transactional outbox

**Context.** Booking committed to PostgreSQL and then published to RabbitMQ. A crash between the two lost
the event. Expiry events return tickets to sale, so a lost event means tickets nobody can buy.

**Decision.** The event is inserted into `outbox_events` in the same transaction as the state change. A relay
reads unpublished rows every 500 ms, publishes them, and marks a row only after the broker has confirmed it
and routed it to a queue.

**Costs.** Delivery is *at least once*: a crash after the confirm but before the commit publishes again. Every
consumer must be idempotent. Events arrive up to half a second later, and their order is not guaranteed. No
consumer depends on order, because a booking has only one final event.

The relay holds a database transaction while it waits for the broker, for at most 5 seconds. That is
acceptable for one background connection.

**Alternatives.** *Publish inside the transaction:* a rollback after publishing announces something that never
happened. *Change data capture (Debezium):* the same guarantee with less delay, but it needs Kafka Connect or
similar to run and monitor. That is not worth it at this size.
