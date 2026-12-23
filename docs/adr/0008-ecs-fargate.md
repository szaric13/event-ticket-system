# 8. Run on ECS Fargate with managed stores

**Context.** The services are stateless containers. PostgreSQL, Redis and RabbitMQ hold state and are hard to
run well.

**Decision.** Run the services on ECS Fargate, and use RDS, ElastiCache and Amazon MQ for state.

| Choice | Instead of | Because |
|---|---|---|
| Fargate | EC2, EKS | No hosts to patch, and no control plane to run |
| Amazon MQ | SQS and SNS | The same protocol and broker as local development, so tests stay meaningful. SQS would be cheaper and scale to zero, at the price of rewriting messaging |
| One RDS instance per service | One shared instance | Isolation in failure, load and credentials. It costs three times as much; sharing one is reasonable for a demo |
| Service Connect | An internal load balancer | Discovery and retries without paying for another load balancer |
| NAT gateway | VPC endpoints for everything | The services also call an external identity provider. S3 uses a free endpoint, which carries most of the traffic |
| Terraform owns the task definition, the pipeline only its image | Terraform deploys everything | The pipeline's role stays small: it cannot change infrastructure |

**Costs.** Amazon MQ, RDS and the NAT gateway are billed by the hour even when idle.
