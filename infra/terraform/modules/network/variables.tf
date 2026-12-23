variable "name" {
  description = "Prefix for resource names."
  type        = string
}

variable "region" {
  description = "AWS region."
  type        = string
}

variable "cidr_block" {
  description = "Address range of the VPC. A /16 gives each subnet a /20."
  type        = string
}

variable "availability_zones" {
  description = "Zones to use. Named explicitly so that AWS adding a zone never changes the plan."
  type        = list(string)

  validation {
    condition     = length(var.availability_zones) >= 2 && length(var.availability_zones) <= 4
    error_message = "Between two and four availability zones are supported; the load balancer and RDS need at least two."
  }
}

variable "single_nat_gateway" {
  description = "Use one NAT gateway for all zones instead of one per zone."
  type        = bool
}
