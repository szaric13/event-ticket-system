# 5. One queue per consumer, bounded retries, dead letters

**Context.** Both sides declared the same queues, `booking.confirmed` and `booking.expired`. Now two services
need expiry events, and two consumers on one queue *share* its messages: each would miss about half.

**Decision.** Booking declares a topic exchange, `booking.events`. Each consumer declares its own queue and
bindings. Adding a consumer does not touch Booking.

A failing message is retried three times with growing pauses, then moved to `<queue>.dlq`. Requeueing it
instead, which is RabbitMQ's default, repeats it forever and blocks the messages behind it. An alarm watches
the dead-letter queues, because a message there means something was not done.

Queues are quorum queues: replicated, and the only replicated type in RabbitMQ 4. The exchange has a new name
because RabbitMQ refuses to redeclare an existing queue with different settings.

**Costs.** Retries hold up a consumer for a few seconds. Someone must inspect dead letters and replay them;
see [Troubleshooting](../TROUBLESHOOTING.md#messages-in-a-dead-letter-queue). If a consumer has never been
started, its queue does not exist and it misses events published before then.
