# The whole system in one environment. dev and prod call this module with different settings, so they
# can differ in size and redundancy but not in shape.

locals {
  services = {
    inventory = {
      port     = 8083
      paths    = ["/events", "/events/*"]
      database = { name = "event_db", username = "event_user" }
    }
    booking = {
      port     = 8081
      paths    = ["/bookings", "/bookings/*"]
      database = { name = "booking_db", username = "booking_user" }
    }
    notification = {
      port     = 8082
      paths    = [] # consumes events only
      database = { name = "notification_db", username = "notification_user" }
    }
  }

  public_services = { for name, service in local.services : name => service if length(service.paths) > 0 }

  secret_recovery_days = var.deletion_protection ? 30 : 0

  common_environment = {
    SPRING_PROFILES_ACTIVE    = "prod"
    SPRING_RABBITMQ_ADDRESSES = module.broker.amqps_address
    SPRING_RABBITMQ_USERNAME  = module.broker.username
  }

  jwt_environment = {
    SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUERURI = var.jwt_issuer_uri
  }

  extra_environment = {
    inventory = merge(local.jwt_environment, {
      SPRING_DATA_REDIS_HOST = module.cache.host
    })
    booking = merge(local.jwt_environment, {
      # Resolved by ECS Service Connect inside the cluster.
      TICKETVAULT_INVENTORY_URL = "http://inventory:${local.services.inventory.port}"
    })
    notification = {}
  }

  extra_secrets = {
    inventory = {
      SPRING_DATA_REDIS_PASSWORD = module.cache.auth_token_secret_arn
      TICKETVAULT_INTERNALTOKEN  = aws_secretsmanager_secret.internal_token.arn
    }
    booking = {
      TICKETVAULT_INTERNALTOKEN = aws_secretsmanager_secret.internal_token.arn
    }
    notification = {}
  }
}

module "network" {
  source = "../network"

  name               = var.name
  region             = var.region
  cidr_block         = var.cidr_block
  availability_zones = var.availability_zones
  single_nat_gateway = var.single_nat_gateway
}

module "load_balancer" {
  source = "../load-balancer"

  name                = var.name
  vpc_id              = module.network.vpc_id
  subnet_ids          = module.network.public_subnet_ids
  security_group_id   = aws_security_group.load_balancer.id
  certificate_arn     = var.certificate_arn
  deletion_protection = var.deletion_protection

  routes = {
    for index, name in sort(keys(local.public_services)) : name => {
      port     = local.services[name].port
      paths    = local.services[name].paths
      priority = (index + 1) * 10
    }
  }
}

resource "aws_db_subnet_group" "this" {
  name       = var.name
  subnet_ids = module.network.data_subnet_ids
}

module "database" {
  source   = "../database"
  for_each = local.services

  name                  = "${var.name}-${each.key}"
  database_name         = each.value.database.name
  username              = each.value.database.username
  instance_class        = var.database.instance_class
  multi_az              = var.database.multi_az
  backup_retention_days = var.database.backup_retention_days
  performance_insights  = var.database.performance_insights
  subnet_group_name     = aws_db_subnet_group.this.name
  security_group_id     = aws_security_group.database[each.key].id
  deletion_protection   = var.deletion_protection
}

module "cache" {
  source = "../cache"

  name                 = var.name
  node_type            = var.cache.node_type
  replica              = var.cache.replica
  subnet_ids           = module.network.data_subnet_ids
  security_group_id    = aws_security_group.cache.id
  secret_recovery_days = local.secret_recovery_days
}

module "broker" {
  source = "../broker"

  name                 = var.name
  instance_type        = var.broker.instance_type
  cluster              = var.broker.cluster
  subnet_ids           = module.network.data_subnet_ids
  security_group_id    = aws_security_group.broker.id
  secret_recovery_days = local.secret_recovery_days
}

# Shared by Booking and Inventory to authenticate internal calls.
resource "random_password" "internal_token" {
  length  = 48
  special = false
}

resource "aws_secretsmanager_secret" "internal_token" {
  name                    = "${var.name}/internal-token"
  recovery_window_in_days = local.secret_recovery_days
}

resource "aws_secretsmanager_secret_version" "internal_token" {
  secret_id     = aws_secretsmanager_secret.internal_token.id
  secret_string = random_password.internal_token.result
}

resource "aws_ecs_cluster" "this" {
  name = var.name

  setting {
    name  = "containerInsights"
    value = var.container_insights ? "enabled" : "disabled"
  }
}

resource "aws_service_discovery_http_namespace" "this" {
  name = var.name
}

module "service" {
  source   = "../ecs-service"
  for_each = local.services

  name_prefix        = var.name
  name               = each.key
  region             = var.region
  cluster_name       = aws_ecs_cluster.this.name
  namespace_arn      = aws_service_discovery_http_namespace.this.arn
  subnet_ids         = module.network.private_subnet_ids
  security_group_id  = aws_security_group.service[each.key].id
  port               = each.value.port
  cpu                = var.tasks.cpu
  memory             = var.tasks.memory
  min_tasks          = var.tasks.min
  max_tasks          = var.tasks.max
  image_tag          = var.initial_image_tag
  target_group_arn   = contains(keys(local.public_services), each.key) ? module.load_balancer.target_groups[each.key].arn : null
  internal_dns_name  = each.key == "inventory" ? "inventory" : null
  log_retention_days = var.log_retention_days
  disposable         = !var.deletion_protection

  environment = merge(local.common_environment, local.extra_environment[each.key], {
    SPRING_DATASOURCE_URL      = module.database[each.key].jdbc_url
    SPRING_DATASOURCE_USERNAME = module.database[each.key].username
  })

  secrets = merge(local.extra_secrets[each.key], {
    SPRING_DATASOURCE_PASSWORD = module.database[each.key].password_secret_arn
    SPRING_RABBITMQ_PASSWORD   = module.broker.password_secret_arn
  })
}

module "monitoring" {
  source = "../monitoring"

  name                      = var.name
  alarm_email               = var.alarm_email
  load_balancer_arn_suffix  = module.load_balancer.arn_suffix
  target_group_arn_suffixes = { for name, group in module.load_balancer.target_groups : name => group.arn_suffix }
  database_identifiers      = { for name, database in module.database : name => database.identifier }
  broker_name               = module.broker.name
  dead_letter_queues        = ["inventory.release-tickets.dlq", "notification.booking-events.dlq"]
  booking_log_group_name    = module.service["booking"].log_group_name
}

module "github_deploy" {
  source = "../github-deploy"

  name               = var.name
  repository         = var.github_repository
  github_environment = var.github_environment
  oidc_provider_arn  = var.github_oidc_provider_arn
  repository_arns    = [for service in module.service : service.repository_arn]
  service_arns       = [for service in module.service : service.service_arn]
  passable_role_arns = flatten([for service in module.service : service.role_arns])
}
