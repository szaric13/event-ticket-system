# Runs against a mocked provider: no credentials, no network calls and no cost.
mock_provider "aws" {
  source = "../../testing/aws"
}

variables {
  jwt_issuer_uri = "https://issuer.example.com"
}

run "is_cheap_and_disposable" {
  assert {
    condition     = module.platform.nat_gateway_count == 1
    error_message = "dev should pay for one NAT gateway only."
  }
  assert {
    condition     = alltrue([for db in module.platform.database_settings : !db.multi_az && !db.deletion_protection])
    error_message = "dev databases should be single-zone and deletable."
  }
}

run "still_protects_data" {
  assert {
    condition     = alltrue([for db in module.platform.database_settings : db.storage_encrypted && !db.publicly_accessible])
    error_message = "Databases must be encrypted and private in every environment."
  }
}
