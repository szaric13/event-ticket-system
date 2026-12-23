variable "certificate_arn" {
  description = "ACM certificate. Without one, dev serves plain HTTP."
  type        = string
  default     = null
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
