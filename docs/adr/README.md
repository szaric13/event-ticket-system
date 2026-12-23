# Decision records

Each record gives the context, the decision and what it costs.

| # | Decision |
|---|---|
| [1](0001-postgresql-decides-redis-filters.md) | PostgreSQL decides who gets a ticket; Redis filters |
| [2](0002-expire-with-a-database-sweep.md) | Expire bookings with a database sweep, not Redis TTL |
| [3](0003-transactional-outbox.md) | Publish events through a transactional outbox |
| [4](0004-booking-is-a-small-saga.md) | Treat a booking as a small saga with idempotent steps |
| [5](0005-one-queue-per-consumer.md) | One queue per consumer, bounded retries, dead letters |
| [6](0006-authentication.md) | JWT for users, a shared token between services |
| [7](0007-left-out.md) | What was left out, and when to reconsider |
| [8](0008-ecs-fargate.md) | Run on ECS Fargate with managed stores |
| [9](0009-terraform-without-an-account.md) | Test Terraform without an AWS account |
