#!/usr/bin/env bash
# Applies part of the Terraform to LocalStack, checks that a second plan is empty, and destroys it.
# Everything stays on this machine. See infra/terraform/localstack/main.tf for what is covered.
set -euo pipefail
cd "$(dirname "$0")/../infra/terraform/localstack"

# The last release that runs without an account. Newer images need an auth token, and this one no
# longer receives updates, so use it for tests only.
image=localstack/localstack:4.14.0
name=ticketvault-localstack

# A profile or key from the environment must not take part, even though the provider ignores it.
unset AWS_PROFILE AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY AWS_SESSION_TOKEN

work=$(mktemp -d)
trap 'docker rm -f "$name" > /dev/null 2>&1; rm -rf "$work"' EXIT

docker run -d --name "$name" -p 127.0.0.1:4566:4566 "$image" > /dev/null
for _ in $(seq 60); do
    curl -sf http://localhost:4566/_localstack/health > /dev/null && break
    sleep 1
done

terraform init -input=false -no-color > /dev/null
state=(-state="$work/terraform.tfstate" -input=false -no-color)

terraform apply -auto-approve "${state[@]}" | tail -1
echo "Planning again; anything but an empty plan fails:"
terraform plan -detailed-exitcode "${state[@]}" | tail -3
terraform destroy -auto-approve "${state[@]}" | tail -1
