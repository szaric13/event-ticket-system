# Amazon MQ for RabbitMQ: the same broker and protocol as in local development.

resource "random_password" "this" {
  length  = 32
  special = false
}

resource "aws_secretsmanager_secret" "this" {
  name                    = "${var.name}/broker-password"
  recovery_window_in_days = var.secret_recovery_days
}

resource "aws_secretsmanager_secret_version" "this" {
  secret_id     = aws_secretsmanager_secret.this.id
  secret_string = random_password.this.result
}

resource "aws_mq_broker" "this" {
  broker_name        = var.name
  engine_type        = "RabbitMQ"
  engine_version     = "4.2"
  host_instance_type = var.instance_type

  deployment_mode     = var.cluster ? "CLUSTER_MULTI_AZ" : "SINGLE_INSTANCE"
  subnet_ids          = var.cluster ? var.subnet_ids : slice(var.subnet_ids, 0, 1)
  security_groups     = [var.security_group_id]
  publicly_accessible = false

  auto_minor_version_upgrade = true

  user {
    username = "ticketvault"
    password = random_password.this.result
  }

  logs {
    general = true
  }
}
