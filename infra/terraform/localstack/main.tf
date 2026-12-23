# Applies for real, against LocalStack, the modules whose services its free edition emulates: EC2
# networking, IAM, CloudWatch and SNS. ECS, ECR, RDS, ElastiCache, Amazon MQ and load balancing need a
# paid edition, so those modules are covered by mocked tests only. Run scripts/localstack-test.sh.

locals {
  localstack = "http://localhost:4566"
}

provider "aws" {
  region = "eu-central-1"

  # Fixed fake credentials and local endpoints: this configuration cannot reach an AWS account.
  access_key                  = "test"
  secret_key                  = "test"
  skip_credentials_validation = true
  skip_metadata_api_check     = true
  skip_requesting_account_id  = true

  endpoints {
    cloudwatch = local.localstack
    ec2        = local.localstack
    iam        = local.localstack
    logs       = local.localstack
    sns        = local.localstack
    sts        = local.localstack
  }
}

module "network" {
  source = "../modules/network"

  name               = "ticketvault-local"
  region             = "eu-central-1"
  cidr_block         = "10.0.0.0/16"
  availability_zones = ["eu-central-1a", "eu-central-1b"]
  single_nat_gateway = true
}

module "github_deploy" {
  source = "../modules/github-deploy"

  name               = "ticketvault-local"
  repository         = "owner/repository"
  github_environment = "local"
  repository_arns    = ["arn:aws:ecr:eu-central-1:000000000000:repository/ticketvault-local/booking"]
  service_arns       = ["arn:aws:ecs:eu-central-1:000000000000:service/ticketvault-local/booking"]
  passable_role_arns = ["arn:aws:iam::000000000000:role/ticketvault-local-booking-task"]
}

resource "aws_cloudwatch_log_group" "booking" {
  name              = "/ecs/ticketvault-local-booking"
  retention_in_days = 1
}

module "monitoring" {
  source = "../modules/monitoring"

  name                      = "ticketvault-local"
  load_balancer_arn_suffix  = "app/local/1"
  target_group_arn_suffixes = { booking = "targetgroup/local/1" }
  database_identifiers      = { booking = "ticketvault-local-booking" }
  broker_name               = "ticketvault-local"
  dead_letter_queues        = ["notification.booking-events.dlq"]
  booking_log_group_name    = aws_cloudwatch_log_group.booking.name
}
