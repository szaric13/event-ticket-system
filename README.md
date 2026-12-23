# TicketVault

[![CI](https://github.com/szaric13/event-ticket-system/actions/workflows/ci.yml/badge.svg)](https://github.com/szaric13/event-ticket-system/actions/workflows/ci.yml)

A ticket booking backend built around one hard question: **how do you sell the last ticket exactly once**
when requests race, clients retry, servers crash and messages arrive twice?

Three Spring Boot services on Java 21, with PostgreSQL, Valkey (Redis), RabbitMQ, Docker and Terraform for
AWS.

## Run it

You need Docker with Compose. Nothing else.

```bash
docker compose up --build --wait
```

| | |
|---|---|
| Booking API | http://localhost:8081/swagger-ui.html |
| Inventory API | http://localhost:8083/swagger-ui.html |
| RabbitMQ console | http://localhost:15672 (`guest` / `guest`) |

Create an event, book two tickets and confirm them:

```bash
admin=$(scripts/dev-token.sh admin events:write)
alice=$(scripts/dev-token.sh alice)
```
```bash
curl -s localhost:8083/events -H "Authorization: Bearer $admin" \
  -H 'Content-Type: application/json' -d '{"name":"Concert","capacity":100}'
```
```bash
curl -s localhost:8081/bookings -H "Authorization: Bearer $alice" -H 'Idempotency-Key: my-first-booking' \
  -H 'Content-Type: application/json' -d '{"eventId":1,"ticketCount":2}'
```
```bash
curl -s -X POST localhost:8081/bookings/1/confirm -H "Authorization: Bearer $alice"
```

Send the booking request again: you get the same booking, not two more tickets. On Windows, run the scripts
in Git Bash.

## How it works

```mermaid
flowchart LR
    client([Client])
    subgraph Booking
        B[Booking service] --> BDB[(PostgreSQL<br/>bookings + outbox)]
    end
    subgraph Inventory
        I[Inventory service] --> IDB[(PostgreSQL<br/>events + reservations)]
        I -.->|admission gate| R[(Valkey)]
    end
    subgraph Notification
        N[Notification service] --> NDB[(PostgreSQL)]
    end
    client -->|JWT| B
    client --> I
    B -->|"1. reserve(reservationId)"| I
    B -->|2. events from the outbox| X{{RabbitMQ<br/>booking.events}}
    X -->|expired, failed| I
    X -->|confirmed, expired| N
```

Booking records the request, asks Inventory to hold the tickets, and gives the customer 15 minutes to
confirm. If they do not, the booking expires and an event tells Inventory to put the tickets back on sale.

| What can go wrong | What prevents it |
|---|---|
| Two customers buy the last ticket | One conditional `UPDATE` decides, backed by a `CHECK` constraint |
| Redis is down or holds a wrong number | Redis only filters hopeless requests. PostgreSQL decides |
| A client retries after a timeout | An `Idempotency-Key` returns the original booking |
| Booking crashes while calling Inventory | The booking is saved first. A sweep later releases whatever was held |
| Confirm and expiry happen together | Both lock the row and check its state, so one wins |
| Several instances expire the same booking | `FOR UPDATE SKIP LOCKED` hands each row to one instance |
| The broker is down when a booking is confirmed | The event is stored in the same transaction and published later |
| An event is delivered twice | Consumers recognise its ID and do nothing the second time |
| A release arrives before the reservation it cancels | It leaves a marker that makes the late reservation fail |
| A message can never be processed | After a few attempts it moves to a dead-letter queue |

Each row is covered by a test that provokes the failure.

## Tests

| Command | What it does | Needs |
|---|---|---|
| `./mvnw test` | Unit tests | Java 21 |
| `./mvnw verify` | Adds integration tests on real PostgreSQL, Valkey and RabbitMQ containers | + Docker |
| `scripts/e2e.sh` | Checks the running system from the outside | The stack, started with `BOOKING_HOLD=10s` |
| `scripts/terraform-check.sh` | Formats, validates and tests Terraform against a mocked AWS | Terraform 1.10+ |
| `scripts/localstack-test.sh` | Applies the network, IAM and monitoring modules to LocalStack | + Docker |

Worth reading first:
[`ReservationIT`](event-inventory-service/src/test/java/com/example/event_inventory_service/ReservationIT.java)
races 300 buyers for 50 tickets and keeps selling correctly while Redis is frozen, and
[`ExpiryIT`](booking-service/src/test/java/com/example/booking_service/ExpiryIT.java) races confirmation
against expiry.

## AWS

[Terraform](infra/terraform) describes ECS Fargate, an Application Load Balancer, RDS, ElastiCache and
Amazon MQ across isolated subnets. **It has never been applied to a real AWS account.** It is validated
offline, and [the AWS guide](docs/aws/ARCHITECTURE.md) states exactly what that does and does not prove.

## Documentation

| | |
|---|---|
| [Audit of the original system](docs/architecture/CURRENT_STATE.md) | What was wrong, with reproductions |
| [Target architecture](docs/architecture/TARGET_ARCHITECTURE.md) | The booking lifecycle and the patterns used or rejected |
| [Decision records](docs/adr/README.md) | Why it is built this way, and what each choice costs |
| [API](docs/API.md) · [Database](docs/DATABASE.md) | Contracts, errors, events, schemas |
| [AWS architecture](docs/aws/ARCHITECTURE.md) · [Terraform and deployment](docs/aws/DEPLOYMENT.md) | Cloud design and usage |
| [Upgrading](docs/UPGRADING.md) | Moving an existing deployment to this version |
| [Render demo](docs/RENDER.md) | The free hosted demo and its Swagger pages |
| [Troubleshooting](docs/TROUBLESHOOTING.md) | Symptoms, causes and checks |

## Not included

- **Payment.** `confirm` stands in for a payment provider's callback.
- **Email.** Notifications are stored, not sent.
- **A login.** Tokens come from any OpenID Connect provider. Locally, `scripts/dev-token.sh` signs them.

## Author

**Strahinja Zarić** · Java, Spring Boot, distributed systems
