variable "name" {
  description = "Load balancer name."
  type        = string
}

variable "vpc_id" {
  type = string
}

variable "subnet_ids" {
  description = "Public subnets."
  type        = list(string)
}

variable "security_group_id" {
  type = string
}

variable "certificate_arn" {
  description = "ACM certificate. Without one the load balancer serves plain HTTP, which only suits a throwaway environment."
  type        = string
  default     = null
}

variable "deletion_protection" {
  type = bool
}

variable "routes" {
  description = "Services exposed to the internet and the exact paths that reach them."
  type = map(object({
    port     = number
    priority = number
    paths    = list(string)
  }))

  validation {
    condition = alltrue([
      for path in flatten([for route in values(var.routes) : route.paths]) :
      path != "*" && path != "/*" && !startswith(path, "/internal") && !startswith(path, "/actuator")
    ])
    error_message = "Routes must not expose /internal, /actuator or everything."
  }
}
