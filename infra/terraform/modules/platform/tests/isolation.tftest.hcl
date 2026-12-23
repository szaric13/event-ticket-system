# Who can reach what. Runs against a mocked provider.
mock_provider "aws" {
  source = "../../testing/aws"
}

variables {
  name                = "ticketvault-test"
  region              = "eu-central-1"
  availability_zones  = ["eu-central-1a", "eu-central-1b"]
  cidr_block          = "10.0.0.0/16"
  single_nat_gateway  = true
  deletion_protection = false
  jwt_issuer_uri      = "https://issuer.example.com"
  database            = { instance_class = "db.t4g.micro", multi_az = false, backup_retention_days = 1, performance_insights = false }
  cache               = { node_type = "cache.t4g.micro", replica = false }
  broker              = { instance_type = "mq.m7g.medium", cluster = false }
  tasks               = { cpu = 512, memory = 1024, min = 1, max = 2 }
  container_insights  = false
  log_retention_days  = 7
  github_repository   = "owner/repository"
  github_environment  = "test"
}

run "network_isolation" {
  assert {
    condition = toset(keys(aws_vpc_security_group_ingress_rule.internal)) == toset([
      "load-balancer-to-booking", "load-balancer-to-inventory",
      "booking-to-inventory", "inventory-to-cache",
      "booking-to-its-database", "inventory-to-its-database", "notification-to-its-database",
      "booking-to-broker", "inventory-to-broker", "notification-to-broker",
    ])
    error_message = "The set of allowed connections changed. If that is intended, update this list."
  }
  assert {
    condition = alltrue([
      for name in ["booking", "inventory", "notification"] :
      aws_vpc_security_group_ingress_rule.internal["${name}-to-its-database"].referenced_security_group_id
      == aws_security_group.service[name].id
      && aws_vpc_security_group_ingress_rule.internal["${name}-to-its-database"].security_group_id
      == aws_security_group.database[name].id
    ])
    error_message = "Each database must accept connections from its own service only."
  }
  assert {
    condition = alltrue([
      for rule in aws_vpc_security_group_ingress_rule.internet :
      rule.security_group_id == aws_security_group.load_balancer.id
    ])
    error_message = "Only the load balancer may accept traffic from the internet."
  }
}

run "issuer_must_use_https" {
  command = plan
  variables {
    jwt_issuer_uri = "http://issuer.example.com"
  }
  expect_failures = [var.jwt_issuer_uri]
}
