# Valkey for the availability counters. They are rebuilt from PostgreSQL on demand, so there are no
# snapshots, and a replica buys speed during a failover rather than durability.

resource "random_password" "this" {
  length  = 32
  special = false
}

resource "aws_secretsmanager_secret" "this" {
  name                    = "${var.name}/cache-auth-token"
  recovery_window_in_days = var.secret_recovery_days
}

resource "aws_secretsmanager_secret_version" "this" {
  secret_id     = aws_secretsmanager_secret.this.id
  secret_string = random_password.this.result
}

resource "aws_elasticache_subnet_group" "this" {
  name       = var.name
  subnet_ids = var.subnet_ids
}

resource "aws_elasticache_replication_group" "this" {
  replication_group_id = var.name
  description          = "Availability counters for ${var.name}"
  engine               = "valkey"
  engine_version       = "8.0"
  node_type            = var.node_type

  num_cache_clusters         = var.replica ? 2 : 1
  automatic_failover_enabled = var.replica
  multi_az_enabled           = var.replica

  subnet_group_name  = aws_elasticache_subnet_group.this.name
  security_group_ids = [var.security_group_id]

  at_rest_encryption_enabled = true
  transit_encryption_enabled = true
  auth_token                 = random_password.this.result
}
