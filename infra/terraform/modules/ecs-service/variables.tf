variable "name_prefix" {
  description = "Environment prefix, for example ticketvault-dev."
  type        = string
}

variable "name" {
  type = string
}

variable "region" {
  type = string
}

variable "cluster_name" {
  type = string
}

variable "namespace_arn" {
  description = "Service Connect namespace."
  type        = string
}

variable "subnet_ids" {
  type = list(string)
}

variable "security_group_id" {
  type = string
}

variable "port" {
  type = number
}

variable "cpu" {
  type = number
}

variable "memory" {
  type = number
}

variable "min_tasks" {
  type = number
}

variable "max_tasks" {
  type = number

  validation {
    condition     = var.max_tasks >= var.min_tasks
    error_message = "max_tasks must be at least min_tasks."
  }
}

variable "image_tag" {
  description = "Used for the first task definition only; the deployment workflow sets the tag afterwards."
  type        = string
}

variable "environment" {
  description = "Plain settings. Anyone who can describe the task definition can read them."
  type        = map(string)

  validation {
    condition     = !anytrue([for key in keys(var.environment) : can(regex("PASSWORD|TOKEN|SECRET", key))])
    error_message = "Passwords, tokens and secrets belong in the secrets variable."
  }
}

variable "secrets" {
  description = "Environment variable name to Secrets Manager ARN."
  type        = map(string)
}

variable "target_group_arn" {
  description = "Load balancer target group, or null for a service that is not public."
  type        = string
  default     = null
}

variable "internal_dns_name" {
  description = "Name other services call this one by, or null if none do."
  type        = string
  default     = null
}

variable "log_retention_days" {
  type = number
}

variable "disposable" {
  description = "Allow the repository to be deleted while it still holds images."
  type        = bool
}
