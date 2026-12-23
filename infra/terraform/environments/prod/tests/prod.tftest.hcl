# Runs against a mocked provider: no credentials, no network calls and no cost.
mock_provider "aws" {
  source = "../../testing/aws"
}

variables {
  jwt_issuer_uri  = "https://issuer.example.com"
  certificate_arn = "arn:aws:acm:eu-central-1:123456789012:certificate/mock"
}

run "survives_a_zone_failure_and_accidental_deletion" {
  assert {
    condition     = module.platform.nat_gateway_count == 3
    error_message = "prod needs a NAT gateway in every zone."
  }
  assert {
    condition = alltrue([
      for db in module.platform.database_settings :
      db.multi_az && db.deletion_protection && db.backup_retention_days >= 7
    ])
    error_message = "prod databases must be multi-zone, protected and backed up for at least a week."
  }
  assert {
    condition     = alltrue([for db in module.platform.database_settings : db.storage_encrypted && !db.publicly_accessible])
    error_message = "Databases must be encrypted and private in every environment."
  }
}

run "refuses_to_start_without_a_certificate" {
  command = plan
  variables {
    certificate_arn = ""
  }
  expect_failures = [var.certificate_arn]
}
