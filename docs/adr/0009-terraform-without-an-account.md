# 9. Test Terraform without an AWS account

**Context.** The budget is zero, and there is no AWS account. `terraform validate` alone catches little: it
accepts a database open to the internet.

**Decision.** Two layers:

1. **`terraform test` with a mocked provider**, for every module that matters and both environments. The tests
   assert decisions: which connections are allowed, that `/internal` cannot be routed, what a role may pass,
   that production databases are protected.
2. **A real apply against LocalStack** for the modules it can emulate for free: networking, IAM, alarms. The
   script also checks that a second plan is empty.

LocalStack stopped offering a version without an account in March 2026. The script pins 4.14.0, the last such
release. It receives no updates, so it is suitable for tests only. It does not emulate ECS, ECR, RDS,
ElastiCache, Amazon MQ or load balancers.

**Costs.** AWS itself has never accepted this configuration. See
[what is and is not proven](../aws/ARCHITECTURE.md#what-has-been-verified).
