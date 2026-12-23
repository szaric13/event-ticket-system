# Who may talk to whom. Rules refer to groups rather than addresses, so they keep holding as tasks come
# and go. Each service reaches its own database and nobody else's.

resource "aws_security_group" "load_balancer" {
  name        = "${var.name}-load-balancer"
  description = "Public entry point"
  vpc_id      = module.network.vpc_id
}

resource "aws_security_group" "service" {
  for_each = local.services

  name        = "${var.name}-${each.key}"
  description = "Tasks of the ${each.key} service"
  vpc_id      = module.network.vpc_id
}

resource "aws_security_group" "database" {
  for_each = local.services

  name        = "${var.name}-${each.key}-database"
  description = "PostgreSQL of the ${each.key} service"
  vpc_id      = module.network.vpc_id
}

resource "aws_security_group" "cache" {
  name        = "${var.name}-cache"
  description = "Valkey"
  vpc_id      = module.network.vpc_id
}

resource "aws_security_group" "broker" {
  name        = "${var.name}-broker"
  description = "RabbitMQ"
  vpc_id      = module.network.vpc_id
}

locals {
  # Every allowed connection inside the VPC. Each one becomes an egress and an ingress rule.
  connections = merge(
    { for name, service in local.public_services : "load-balancer-to-${name}" => {
      from = aws_security_group.load_balancer.id, to = aws_security_group.service[name].id, port = service.port
    } },
    { for name in keys(local.services) : "${name}-to-its-database" => {
      from = aws_security_group.service[name].id, to = aws_security_group.database[name].id, port = 5432
    } },
    { for name in keys(local.services) : "${name}-to-broker" => {
      from = aws_security_group.service[name].id, to = aws_security_group.broker.id, port = 5671
    } },
    {
      inventory-to-cache = {
        from = aws_security_group.service["inventory"].id, to = aws_security_group.cache.id, port = 6379
      }
      booking-to-inventory = {
        from = aws_security_group.service["booking"].id
        to   = aws_security_group.service["inventory"].id
        port = local.services.inventory.port
      }
    },
  )
}

resource "aws_vpc_security_group_egress_rule" "internal" {
  for_each = local.connections

  description                  = each.key
  security_group_id            = each.value.from
  referenced_security_group_id = each.value.to
  ip_protocol                  = "tcp"
  from_port                    = each.value.port
  to_port                      = each.value.port
}

resource "aws_vpc_security_group_ingress_rule" "internal" {
  for_each = local.connections

  description                  = each.key
  security_group_id            = each.value.to
  referenced_security_group_id = each.value.from
  ip_protocol                  = "tcp"
  from_port                    = each.value.port
  to_port                      = each.value.port
}

resource "aws_vpc_security_group_ingress_rule" "internet" {
  for_each = toset(var.certificate_arn == null ? ["80"] : ["80", "443"])

  description       = "Internet to load balancer"
  security_group_id = aws_security_group.load_balancer.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = tonumber(each.key)
  to_port           = tonumber(each.key)
}

# For ECR, Secrets Manager, CloudWatch and the identity provider, through the NAT gateway.
# Their addresses change, and security groups cannot match host names.
#trivy:ignore:AWS-0104
resource "aws_vpc_security_group_egress_rule" "https" {
  for_each = local.services

  description       = "AWS APIs and identity provider"
  security_group_id = aws_security_group.service[each.key].id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
}
