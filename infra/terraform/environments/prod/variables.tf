variable "certificate_arn" {
  description = "ACM certificate. Required: production never serves plain HTTP."
  type        = string

  validation {
    condition     = startswith(var.certificate_arn, "arn:aws:acm:")
    error_message = "Production needs an ACM certificate ARN."
  }
}

variable "jwt_issuer_uri" {
  description = "OpenID Connect issuer, for example an Amazon Cognito user pool."
  type        = string
}

variable "alarm_email" {
  type    = string
  default = null
}

variable "github_oidc_provider_arn" {
  description = "Set when the account already has a GitHub OIDC provider."
  type        = string
  default     = null
}
