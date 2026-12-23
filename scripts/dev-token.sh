#!/usr/bin/env bash
# Prints a JWT for the local stack, valid for one hour.
# Usage: scripts/dev-token.sh <user> [scope]      e.g. scripts/dev-token.sh admin events:write
set -euo pipefail

user="${1:?usage: dev-token.sh <user> [scope]}"
scope="${2:-}"
secret="${JWT_HMAC_SECRET:-local-development-only-jwt-signing-secret}"

[[ "$user$scope" =~ ^[A-Za-z0-9:_.\ -]+$ ]] || { echo "unsupported characters in user or scope" >&2; exit 1; }

base64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }

now=$(date +%s)
header=$(printf '{"alg":"HS256","typ":"JWT"}' | base64url)
claims=$(printf '{"sub":"%s","scope":"%s","iat":%d,"exp":%d}' "$user" "$scope" "$now" $((now + 3600)) | base64url)
signature=$(printf '%s.%s' "$header" "$claims" | openssl dgst -sha256 -hmac "$secret" -binary | base64url)
echo "$header.$claims.$signature"
