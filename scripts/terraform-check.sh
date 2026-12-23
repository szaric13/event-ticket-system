#!/usr/bin/env bash
# Formats, validates and tests all Terraform offline. Needs no AWS account and changes nothing in one:
# the backend is disabled and every test uses a mocked provider.
set -euo pipefail
cd "$(dirname "$0")/../infra/terraform"

# Make sure that a mistake cannot reach a real account.
unset AWS_PROFILE AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY AWS_SESSION_TOKEN

terraform fmt -check -recursive -diff

dirs=(environments/dev environments/prod
    modules/platform modules/load-balancer modules/ecs-service modules/github-deploy)

# One at a time, because Terraform's plugin cache does not support concurrent installs.
for dir in "${dirs[@]}"; do
    log=$(terraform -chdir="$dir" init -backend=false -input=false -no-color 2>&1) || { echo "$log"; exit 1; }
done

check() {
    local output
    if output=$({ terraform -chdir="$1" validate -no-color && terraform -chdir="$1" test -no-color; } 2>&1); then
        echo "ok    $1: $(grep -E '^Success! [0-9]+ passed' <<< "$output")"
    else
        printf 'FAIL  %s\n%s\n' "$1" "$output"
        return 1
    fi
}
export -f check

# Three at a time: each run starts its own copy of the large AWS provider.
printf '%s\n' "${dirs[@]}" | xargs -P 3 -I{} bash -c 'check "$1"' _ {}
