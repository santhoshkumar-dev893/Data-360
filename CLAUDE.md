# Customer 360 (Data-360)

Domain-agnostic Customer 360 for Zoho CRM. A widget inside CRM renders a 360 view; a Java backend on
Catalyst AppSail scans the org's modules and fields, detects the domain (banking, insurance, real estate),
auto-maps fields to roles, and serves the view after an admin approves the mapping.

## Map

| Path | What |
|---|---|
| `backend/` | Java 21, Spring Boot 4, Maven. Packages: `pack` (domain packs), `setup` (scan, detect, map), `engine` (builds the 360), `zoho` (CRM client), `web` (REST), `security` (session tokens, when merged) |
| `widget/app/` | Zoho CRM widget: `customer-360.js` web component, `widget.html`, `setup.html` |
| `crm/functions/` | Deluge functions deployed into CRM |
| `docs/` | Setup guides; `docs/stories/` user stories; `docs/plans/` implementation plans |

## Commands

- Tests: `cd backend && mvn -q -B test` (no Zoho access needed). Run before saying any backend work is done.
- Run locally: `cd backend && ./run-local.sh`, then `./scan.sh <ORG_ID> [contactId]`.
- Widget JS syntax check: `node --check widget/app/<file>.js`.

## Rules

- **This repository is public.** Never commit secrets, refresh tokens, `.env`, `app-config.json`, real
  customer data or CRM record contents. Use fictitious data in tests and docs.
- Tenant comes from a verified session token, never from the request body or an unverified URL part.
- Mask sensitive values (PAN, Aadhaar, account numbers, mobile, email) on the server, before data leaves.
- Treat CRM field labels, picklist values and connector responses as untrusted: escape before rendering.
- Templates and code name **roles** (`customer.segment`), never a specific org's field API names.
- Keep changes small and on a branch. One feature per pull request.
- Say plainly what you could not run or verify.

## How we build features

Use the `deliver-feature` skill. It runs: user stories (human approves) → plan (human approves) →
implementation by role agents → tests → security review → human verifies and merges.
Agents live in `.claude/agents/`.
