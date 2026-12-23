# AWS architecture

**Status: designed and tested offline. Never deployed.** The reasons for the main choices are in
[decision 8](../adr/0008-ecs-fargate.md).

```mermaid
flowchart TB
    internet([Internet]) --> ALB
    subgraph VPC
        subgraph public [Public subnets]
            ALB[Application Load Balancer]
            NAT[NAT gateway]
        end
        subgraph private [Private subnets]
            B[Booking<br/>Fargate]
            I[Inventory<br/>Fargate]
            N[Notification<br/>Fargate]
        end
        subgraph data [Data subnets, no internet route]
            BDB[(RDS booking)]
            IDB[(RDS inventory)]
            NDB[(RDS notification)]
            C[(ElastiCache Valkey)]
            MQ{{Amazon MQ RabbitMQ}}
        end
    end
    ALB -->|/bookings| B
    ALB -->|/events| I
    B -->|Service Connect| I
    B --> BDB & MQ
    I --> IDB & C & MQ
    N --> NDB & MQ
    private -.->|HTTPS| NAT -.-> aws[ECR, Secrets Manager,<br/>CloudWatch, identity provider]
```

## Security

- **Network.** The load balancer is the only public entry. Ten connections are allowed inside the VPC, all
  listed in [`security-groups.tf`](../../infra/terraform/modules/platform/security-groups.tf). A test fails if
  that list changes.
- **Paths.** The load balancer forwards `/bookings` and `/events` and answers `404` to everything else. The
  module refuses routes that would expose `/internal` or `/actuator`.
- **Roles.** Each service has an *execution role*, which ECS uses to pull its image, read its own secrets and
  write its own logs, and a *task role*, which is what the application can do. The applications call no AWS
  API, so their task roles have no permissions.
- **Secrets.** Terraform generates passwords and stores them in Secrets Manager. They are also in the Terraform
  state, so the state bucket must be private and encrypted.
- **Encryption.** Storage is encrypted, and so are the connections to all three stores. Traffic between the load
  balancer and the tasks, and between Booking and Inventory, is plain HTTP inside the VPC.

## Failure behaviour

| Failure | Effect |
|---|---|
| A task dies | ECS replaces it. Interrupted bookings are retried by the client or cleaned up by the sweep |
| A bad release | New tasks never become healthy, and ECS rolls back |
| Valkey is down | Slower under load, still correct |
| RabbitMQ is down | Bookings work. Expired tickets return to sale once it is back |
| A database is down | That service is unready. With Multi-AZ, a standby takes over |
| A zone is lost (prod) | Everything has a counterpart in another zone |

Readiness checks only the database, on purpose. If it included Redis or RabbitMQ, an outage of either would
take healthy services out of the load balancer.

## Monitoring

Logs go to CloudWatch as JSON with correlation IDs. Alarms cover server errors, services without healthy tasks,
low database storage, **messages in a dead-letter queue** and **an outbox that cannot publish**. The last two are
failures nobody would otherwise notice.

Application metrics are exposed at `/actuator/prometheus`, but nothing collects them on AWS yet. That would take
an OpenTelemetry collector next to each task, or Amazon Managed Prometheus.

## Environments

| | dev | prod |
|---|---|---|
| Zones / NAT gateways | 2 / 1 | 3 / 3 |
| Databases | `db.t4g.micro`, single zone | `db.t4g.medium`, Multi-AZ, 14 days of backups |
| Valkey | 1 node | 2 nodes with failover |
| RabbitMQ | 1 node | 3-node cluster |
| Tasks per service | 1–2 | 2–10 |
| HTTPS | Optional | Required |
| Deletion protection | No | Yes |

**Neither is free.** Even idle, dev pays by the hour for three databases, a broker, a cache, a NAT gateway, a load
balancer and three tasks. Price it with the [AWS calculator](https://calculator.aws/) before applying anything.

## What has been verified

| | Verified | How |
|---|---|---|
| Syntax, types, module wiring | Yes | `terraform validate` |
| Security rules, IAM scope, environment differences | Yes, as configured | `terraform test` with a mocked provider |
| VPC, IAM role, alarms, log filter can be created | Yes, in an emulator | LocalStack |
| The images start and work together | Yes | Docker Compose and the end-to-end test |
| **AWS accepts the configuration** | **No** | Needs an account |
| **ECS, RDS, ElastiCache, Amazon MQ and ALB behaviour** | **No** | Needs an account |
| **TLS to the stores, Service Connect, auto scaling, rollback** | **No** | Needs an account |
| **The deployment workflow** | **No**, only linted | Needs an account |

Expect the first real apply to need corrections. Likely places are instance types available in the region,
service quotas, and Amazon MQ's constraints on subnets.

## Known limitations

- The applications connect as the database's master user. A separate, less privileged user would be better.
- `sslmode=require` encrypts the database connection but does not verify the server. `verify-full` needs the RDS
  certificate bundle in the image.
- All services share one RabbitMQ user.
- There is no WAF, and VPC flow logs and load balancer access logs are off.
