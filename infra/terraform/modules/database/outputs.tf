output "identifier" {
  value = aws_db_instance.this.identifier
}

output "jdbc_url" {
  value = "jdbc:postgresql://${aws_db_instance.this.address}:${aws_db_instance.this.port}/${aws_db_instance.this.db_name}?sslmode=require"
}

output "username" {
  value = aws_db_instance.this.username
}

output "password_secret_arn" {
  value = aws_secretsmanager_secret.this.arn
}

output "settings" {
  description = "The safety-relevant settings, exposed so that environments can be tested."
  value = {
    multi_az              = aws_db_instance.this.multi_az
    deletion_protection   = aws_db_instance.this.deletion_protection
    backup_retention_days = aws_db_instance.this.backup_retention_period
    publicly_accessible   = aws_db_instance.this.publicly_accessible
    storage_encrypted     = aws_db_instance.this.storage_encrypted
  }
}
