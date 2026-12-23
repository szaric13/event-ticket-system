variable "name" {
  type = string
}

variable "alarm_email" {
  description = "Address that receives alarms, or null for none."
  type        = string
  default     = null
}

variable "kms_key_id" {
  description = "Key for the alarm topic. The AWS managed SNS key does not work here: CloudWatch may not use it."
  type        = string
  default     = null
}

variable "load_balancer_arn_suffix" {
  type = string
}

variable "target_group_arn_suffixes" {
  type = map(string)
}

variable "database_identifiers" {
  type = map(string)
}

variable "broker_name" {
  type = string
}

variable "dead_letter_queues" {
  type = set(string)
}

variable "booking_log_group_name" {
  type = string
}
