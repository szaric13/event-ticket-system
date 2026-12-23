# Implementation plan

One task, one tested commit. Finding numbers refer to
[CURRENT_STATE.md](docs/architecture/CURRENT_STATE.md).

| # | Task | Fixes | Status |
|---|---|---|---|
| 1 | Audit, target architecture, plan | – | Done |
| 2 | Shared Maven parent, dependency clean-up, remove crash recording | M8–M10 | To do |
| 3 | Inventory: durable, idempotent reservations; Flyway; validation; error contract | C2, C3, C5, M1, M2 | To do |
| 4 | Booking: lifecycle, idempotency keys, reliable expiry, outbox, JWT | C1, C4, C6, C7, H1–H4, H6, H7 | To do |
| 5 | Notification: idempotent consumer, dead-letter queue | H5 | To do |
| 6 | Containers and one-command local stack, end-to-end smoke test | M6 | To do |
| 7 | Terraform modules, environments and offline tests | – | To do |
| 8 | CI: tests, images, Terraform, scanning; gated deployment workflow | M3 | To do |
| 9 | Portfolio documentation and decision records | – | To do |

Tests, metrics, logging and health checks ship with the service they belong to (tasks 3–5), not as a
separate phase.

## Constraints

- AWS budget is EUR 0: no real AWS resources, credentials or `terraform apply` against AWS.
- Deployment automation stays disabled until explicitly approved.
- No force pushes, amended commits or skipped tests.
