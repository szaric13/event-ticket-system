output "name" {
  value = aws_mq_broker.this.broker_name
}

output "amqps_address" {
  description = "For example amqps://b-1234.mq.eu-central-1.on.aws:5671."
  value       = one(aws_mq_broker.this.instances).endpoints[0]
}

output "username" {
  value = one(aws_mq_broker.this.user).username
}

output "password_secret_arn" {
  value = aws_secretsmanager_secret.this.arn
}
