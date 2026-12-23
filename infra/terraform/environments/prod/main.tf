# Survives the loss of one availability zone, and refuses to be deleted by accident.

module "platform" {
  source = "../../modules/platform"

  name                = "ticketvault-prod"
  region              = "eu-central-1"
  availability_zones  = ["eu-central-1a", "eu-central-1b", "eu-central-1c"]
  cidr_block          = "10.20.0.0/16"
  single_nat_gateway  = false
  deletion_protection = true

  certificate_arn = var.certificate_arn
  jwt_issuer_uri  = var.jwt_issuer_uri

  database = {
    instance_class        = "db.t4g.medium"
    multi_az              = true
    backup_retention_days = 14
    performance_insights  = true
  }
  cache = {
    node_type = "cache.t4g.small"
    replica   = true
  }
  broker = {
    instance_type = "mq.m7g.large"
    cluster       = true
  }
  tasks = {
    cpu    = 1024
    memory = 2048
    min    = 2
    max    = 10
  }

  container_insights = true
  log_retention_days = 90
  alarm_email        = var.alarm_email

  github_repository        = "szaric13/event-ticket-system"
  github_environment       = "prod"
  github_oidc_provider_arn = var.github_oidc_provider_arn
}
