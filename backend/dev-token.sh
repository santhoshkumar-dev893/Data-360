#!/usr/bin/env bash
# Usage: ./dev-token.sh <ORG_ID> [profile] [record_id]
# Mints a 5-minute session token for local testing, signed the same way as the c360_session CRM function.
# Reads C360_SESSION_SECRET from the environment or from backend/.env. Never use this against production.
set -euo pipefail
cd "$(dirname "$0")"
if [ -z "${C360_SESSION_SECRET:-}" ] && [ -f .env ]; then set -a; . ./.env; set +a; fi
: "${C360_SESSION_SECRET:?set C360_SESSION_SECRET (or put it in backend/.env)}"
ORG=${1:?org id}; PROFILE=${2:-Administrator}; RID=${3:-}
EXP=$(( $(date +%s) * 1000 + 300000 ))
PAYLOAD=$(printf '{"org":"%s","uid":"dev","email":"dev@localhost","profile":"%s","role":"dev","rid":"%s","exp_ms":%s}' \
  "$ORG" "$PROFILE" "$RID" "$EXP" | base64 | tr -d '\n')
SIG=$(printf '%s' "$PAYLOAD" | openssl dgst -sha256 -hmac "$C360_SESSION_SECRET" -binary | base64 | tr -d '\n')
echo "$PAYLOAD.$SIG"
