mock_provider "aws" {
  source = "../../testing/aws"
}

variables {
  name                = "test"
  vpc_id              = "vpc-1"
  subnet_ids          = ["subnet-1", "subnet-2"]
  security_group_id   = "sg-1"
  deletion_protection = false
  routes              = { booking = { port = 8081, priority = 10, paths = ["/bookings", "/bookings/*"] } }
}

run "unlisted_paths_get_a_404" {
  assert {
    condition     = one(aws_lb_listener.http.default_action).fixed_response[0].status_code == "404"
    error_message = "Requests that match no route must not reach a service."
  }
}

run "http_redirects_once_there_is_a_certificate" {
  variables {
    certificate_arn = "arn:aws:acm:eu-central-1:123456789012:certificate/mock"
  }
  assert {
    condition     = one(aws_lb_listener.http.default_action).redirect[0].protocol == "HTTPS"
    error_message = "With a certificate, HTTP must only redirect."
  }
}

run "internal_paths_cannot_be_exposed" {
  command = plan
  variables {
    routes = { inventory = { port = 8083, priority = 10, paths = ["/events", "/internal/*"] } }
  }
  expect_failures = [var.routes]
}

run "actuator_cannot_be_exposed" {
  command = plan
  variables {
    routes = { inventory = { port = 8083, priority = 10, paths = ["/actuator/*"] } }
  }
  expect_failures = [var.routes]
}
