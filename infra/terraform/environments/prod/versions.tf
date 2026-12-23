terraform {
  required_version = ">= 1.10"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.75"
    }
  }

  # Settings come from backend.hcl; see backend.hcl.example. The state holds generated passwords, so
  # the bucket must be private, encrypted and versioned.
  backend "s3" {}
}

provider "aws" {
  region = "eu-central-1"

  default_tags {
    tags = {
      Project     = "ticketvault"
      Environment = "prod"
      ManagedBy   = "terraform"
    }
  }
}
