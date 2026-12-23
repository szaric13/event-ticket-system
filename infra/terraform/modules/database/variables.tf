variable "name" {
  type = string
}

variable "database_name" {
  type = string
}

variable "username" {
  type = string
}

variable "engine_version" {
  description = "PostgreSQL major version. AWS applies minor versions in the maintenance window."
  type        = string
  default     = "16"
}

variable "instance_class" {
  type = string
}

variable "subnet_group_name" {
  type = string
}

variable "security_group_id" {
  type = string
}

variable "multi_az" {
  description = "Keep a synchronous standby in another zone."
  type        = bool
}

variable "backup_retention_days" {
  type = number
}

variable "performance_insights" {
  type = bool
}

variable "deletion_protection" {
  description = "Refuse deletion, and take a final snapshot when it is eventually allowed."
  type        = bool
}
