variable "name" {
  type = string
}

variable "node_type" {
  type = string
}

variable "replica" {
  description = "Run a second node in another zone with automatic failover."
  type        = bool
}

variable "subnet_ids" {
  type = list(string)
}

variable "security_group_id" {
  type = string
}

variable "secret_recovery_days" {
  type = number
}
