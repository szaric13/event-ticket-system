variable "name" {
  type = string
}

variable "repository" {
  description = "GitHub repository as owner/name."
  type        = string

  validation {
    condition     = can(regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$", var.repository))
    error_message = "Use the form owner/name, without wildcards."
  }
}

variable "github_environment" {
  description = "GitHub environment allowed to assume the role."
  type        = string
}

variable "oidc_provider_arn" {
  description = "Existing GitHub OIDC provider in this account, or null to create it."
  type        = string
  default     = null
}

variable "repository_arns" {
  description = "ECR repositories images may be pushed to."
  type        = list(string)
}

variable "service_arns" {
  type = list(string)
}

variable "passable_role_arns" {
  type = list(string)
}
