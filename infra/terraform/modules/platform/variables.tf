variable "name" {
  description = "Prefix for every resource. Short, because load balancer names stop at 32 characters."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{1,18}$", var.name))
    error_message = "Use 2 to 19 lower-case letters, digits and hyphens, starting with a letter."
  }
}

variable "region" {
  type = string
}

variable "availability_zones" {
  type = list(string)
}

variable "cidr_block" {
  type = string
}

variable "single_nat_gateway" {
  type = bool
}

variable "certificate_arn" {
  description = "ACM certificate for the load balancer, or null to serve plain HTTP."
  type        = string
  default     = null
}

variable "jwt_issuer_uri" {
  description = "OpenID Connect issuer whose tokens the public APIs accept."
  type        = string

  validation {
    condition     = startswith(var.jwt_issuer_uri, "https://")
    error_message = "The issuer must be an https:// URL."
  }
}

variable "deletion_protection" {
  description = "Protect databases and the load balancer from deletion, and keep deleted secrets recoverable."
  type        = bool
}

variable "database" {
  type = object({
    instance_class        = string
    multi_az              = bool
    backup_retention_days = number
    performance_insights  = bool
  })
}

variable "cache" {
  type = object({
    node_type = string
    replica   = bool
  })
}

variable "broker" {
  type = object({
    instance_type = string
    cluster       = bool
  })
}

variable "tasks" {
  description = "Fargate size and count, for each service."
  type = object({
    cpu    = number
    memory = number
    min    = number
    max    = number
  })
}

variable "container_insights" {
  type = bool
}

variable "log_retention_days" {
  type = number
}

variable "alarm_email" {
  type    = string
  default = null
}

variable "initial_image_tag" {
  description = "Image tag for the first task definitions. Deployments replace it."
  type        = string
  default     = "initial"
}

variable "github_repository" {
  type = string
}

variable "github_environment" {
  type = string
}

variable "github_oidc_provider_arn" {
  type    = string
  default = null
}
