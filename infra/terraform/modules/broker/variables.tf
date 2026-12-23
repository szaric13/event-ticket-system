variable "name" {
  type = string
}

variable "instance_type" {
  description = "RabbitMQ 4 on Amazon MQ runs only on the mq.m7g family."
  type        = string

  validation {
    condition     = startswith(var.instance_type, "mq.m7g.")
    error_message = "RabbitMQ 4 on Amazon MQ requires an mq.m7g instance type."
  }
}

variable "cluster" {
  description = "Run three nodes across zones, so quorum queues survive losing one."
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
