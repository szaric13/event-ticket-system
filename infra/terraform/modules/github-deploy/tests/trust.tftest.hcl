mock_provider "aws" {
  source = "../../testing/aws"
}

variables {
  name               = "test"
  repository         = "owner/repository"
  github_environment = "prod"
  repository_arns    = ["arn:aws:ecr:eu-central-1:123456789012:repository/test/booking"]
  service_arns       = ["arn:aws:ecs:eu-central-1:123456789012:service/test/booking"]
  passable_role_arns = ["arn:aws:iam::123456789012:role/test-booking-task"]
}

run "trusts_one_repository_and_environment" {
  assert {
    condition = (
      jsondecode(aws_iam_role.this.assume_role_policy).Statement[0].Condition.StringEquals["token.actions.githubusercontent.com:sub"]
      == "repo:owner/repository:environment:prod"
    )
    error_message = "The trust policy must name the exact repository and environment."
  }
}

run "can_pass_only_the_task_roles" {
  assert {
    condition = one([
      for s in jsondecode(aws_iam_role_policy.this.policy).Statement : s.Resource if s.Action == "iam:PassRole"
    ]) == ["arn:aws:iam::123456789012:role/test-booking-task"]
    error_message = "PassRole must be limited to the task roles."
  }
}

run "refuses_wildcard_repositories" {
  command = plan
  variables {
    repository = "owner/*"
  }
  expect_failures = [var.repository]
}
