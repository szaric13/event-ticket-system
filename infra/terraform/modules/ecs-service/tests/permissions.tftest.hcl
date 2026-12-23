mock_provider "aws" {
  source = "../../testing/aws"
}

variables {
  name_prefix        = "test"
  name               = "booking"
  region             = "eu-central-1"
  cluster_name       = "test"
  namespace_arn      = "arn:aws:servicediscovery:eu-central-1:123456789012:namespace/ns-1"
  subnet_ids         = ["subnet-1"]
  security_group_id  = "sg-1"
  port               = 8081
  cpu                = 512
  memory             = 1024
  min_tasks          = 1
  max_tasks          = 2
  image_tag          = "abc"
  log_retention_days = 7
  disposable         = true
  environment        = { SPRING_PROFILES_ACTIVE = "prod" }
  secrets            = { DB_PASSWORD = "arn:aws:secretsmanager:eu-central-1:123456789012:secret:own" }
}

run "execution_role_is_scoped" {
  assert {
    condition = [
      for s in jsondecode(aws_iam_role_policy.execution.policy).Statement : s.Sid if s.Resource == "*"
    ] == ["RegistryLogin"]
    error_message = "Only the registry login may use a wildcard resource."
  }
  assert {
    condition = one([
      for s in jsondecode(aws_iam_role_policy.execution.policy).Statement : s.Resource if s.Sid == "ReadOwnSecrets"
    ]) == ["arn:aws:secretsmanager:eu-central-1:123456789012:secret:own"]
    error_message = "A service may read its own secrets only."
  }
}

run "rolls_back_failed_deployments_and_stays_private" {
  assert {
    condition     = one(aws_ecs_service.this.deployment_circuit_breaker).rollback
    error_message = "Failed deployments must roll back."
  }
  assert {
    condition     = one(aws_ecs_service.this.network_configuration).assign_public_ip == false
    error_message = "Tasks must not have public addresses."
  }
}

run "secrets_are_refused_as_plain_settings" {
  command = plan
  variables {
    environment = { SPRING_DATASOURCE_PASSWORD = "oops" }
  }
  expect_failures = [var.environment]
}
