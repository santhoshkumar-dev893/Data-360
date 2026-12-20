---
name: user-stories
description: Write user stories, acceptance criteria, functional and security requirements, and edge cases for a Customer 360 feature. Use before planning or coding any feature.
---

# Writing user stories for Customer 360

Produce one markdown file at `docs/stories/<feature-slug>.md` with the sections below, in this order.
Write for a reviewer who has not seen the conversation. Plain words, short sentences.

## 1. Scope
- **In scope:** one or two sentences naming the user and what they can do after this feature.
- **Out of scope:** the nearby things this feature does not do, so the next feature has a clear start.
- If the request gives no numbers (limits, timeouts, sizes), propose values and mark each with † .
  Collect every † value under Assumptions.

## 2. Epics and stories
Group stories into one to three epics. Each epic: a one-line goal and two or three objectives.

Each story:
- Title: `Story <epic>.<n>: <verb phrase>`
- `As a <specific role>, I want <goal> so that <benefit>.`
  Roles in this product: relationship manager (RM), branch manager (BM), contact-centre agent, CRM
  administrator, security analyst, product team. Never "as a user" or "as a developer".
- 3 to 6 acceptance criteria as bullets. Each one is observable and testable: what the person sees, what
  the API returns, what is stored. No implementation detail unless it is the requirement.
- Each story must be shippable on its own.

## 3. Functional requirements
Table: `ID | The system must... | Stories`. IDs `FR-1`, `FR-2`, ... Every story is covered by at least one row.

## 4. Security requirements
Table: `ID | Area | Requirement`. Always consider, and include where relevant:
tenant isolation, session token checks, CRM permission respect (profiles, field-level security),
server-side masking of PII, secrets handling, rate limiting, input validation and escaping of CRM
metadata, audit logging (who viewed or changed what), data residency (India data centre),
and what must never appear in logs.

## 5. Edge cases and failure scenarios
Table: `Scenario | Expected behavior`. Include at least: missing or renamed CRM fields, empty data,
one integration down while others work, expired session, non-admin user, very large records, two
admins acting at once, and the CRM API limit being reached.

## 6. Assumptions
Bullets. Every † value, and anything taken as already existing.

## 7. Questions to resolve
At most three, each a real decision with the options and what each costs.

## Quality bar
- Every acceptance criterion can become a test.
- No story depends on a later story to be useful.
- Nothing invented about the user's systems: if unknown, it is an assumption or a question.
