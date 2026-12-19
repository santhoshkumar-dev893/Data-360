#!/usr/bin/env bash
# Usage: ./scan.sh <ORG_ID> [contactId]
# Runs the scan, saves the proposal, and if a contact id is given approves it and fetches that contact's 360.
# Every /api call needs a session token; this script mints local ones with dev-token.sh.
set -euo pipefail
cd "$(dirname "$0")"
ORG=${1:?org id}; BASE=${BASE:-http://localhost:8080}/api/v1/tenants/$ORG
ADMIN=$(./dev-token.sh "$ORG" Administrator)
mkdir -p out
curl -sf -X POST -H "Authorization: Bearer $ADMIN" "$BASE/setup/scan" | tee out/proposal.json | python3 -m json.tool
if [ -n "${2:-}" ]; then
  curl -sf -X POST -H "Authorization: Bearer $ADMIN" "$BASE/setup/approve" > /dev/null
  RECORD=$(./dev-token.sh "$ORG" Administrator "$2")
  curl -sf -H "Authorization: Bearer $RECORD" "$BASE/customers/$2/360" | tee out/customer-360.json | python3 -m json.tool
fi
echo "Saved to backend/out/"
