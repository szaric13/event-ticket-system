# Cheap and disposable: one of everything, plain HTTP allowed, and terraform destroy works.

module "platform" {
  source = "../../modules/platform"

  name                = "ticketvault-dev"
  region              = "eu-central-1"
  availability_zones  = ["eu-central-1a", "eu-central-1b"]
  cidr_block          = "10.10.0.0/16"
  single_nat_gateway  = true
  deletion_protection = false

  certificate_arn = var.certificate_arn
  jwt_issuer_uri  = var.jwt_issuer_uri

  database = {
    instance_class        = "db.t4g.micro"
    multi_az              = false
    backup_retention_days = 1
    performance_insights  = false
  }
  cache = {
    node_type = "cache.t4g.micro"
    replica   = false
  }
  broker = {
    instance_type = "mq.m7g.medium"
    cluster       = false
  }
  tasks = {
    cpu    = 512
    memory = 1024
    min    = 1
    max    = 2
  }

  container_insights = false
  log_retention_days = 7
  alarm_email        = var.alarm_email

  github_repository        = "szaric13/event-ticket-system"
  github_environment       = "dev"
  github_oidc_provider_arn = var.github_oidc_provider_arn
}
