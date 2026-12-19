# Phase 0 setup: get Customer 360 running in your CRM with signed sessions

Phase 0 proves the plumbing end to end on the Enterprise build org (data centre: India) and Catalyst project
**Project-Rainfall**:

1. the widget loads on a Contact,
2. the CRM function `c360_session` issues a signed token for the logged-in user,
3. the AppSail backend verifies that token on every call and reads CRM,
4. the 360 view renders.

Steps 1 to 6 below are done once, in this order. Allow about an hour.

## 1. Make a session secret

On your machine:

```
openssl rand -base64 32
```

Keep the output somewhere private. It goes in two places (steps 2 and 5) and must be **identical** in both.
Never commit it: this repository is public.

## 2. CRM: org variable

Setup → Developer Hub → Variables → Create Variable

| Field | Value |
|---|---|
| Name / API name | `c360_session_secret` |
| Type | Single Line |
| Value | the secret from step 1 |

## 3. CRM: connection for the function

Setup → Developer Hub → Connections → Create Connection → Zoho OAuth

| Field | Value |
|---|---|
| Connection name | `c360_crm` (the link name must also be `c360_crm`) |
| Scopes | `ZohoCRM.org.READ`, `ZohoCRM.users.READ` |

Click **Create and Connect**, then approve.

## 4. CRM: the c360_session function

Setup → Developer Hub → Functions → New Function

| Field | Value |
|---|---|
| Function name | `c360_session` |
| Display name | Customer 360 session |
| Category | Standalone |

Paste the contents of [`crm/functions/c360_session.dg`](../crm/functions/c360_session.dg). Add one argument,
`record_id`, of type String. Save.

**Test it:** click *Save & Execute* with `record_id` set to any Contact id. Expect:

```
{"ok":true,"tenant":"60071740245","token":"eyJ...","exp_ms":...,"user":{"email":"...","profile":"Administrator","role":"..."}}
```

If the editor rejects a line, the likely ones are `zoho.encryption.hmacsha256` (try output type `"hex"`;
the backend accepts both) and `zoho.crm.getOrgVariable`. Send me the error text and I'll fix it.

## 5. Backend: deploy to AppSail

Follow "Deploy to Catalyst AppSail" in the [README](../README.md#deploy-to-catalyst-appsail). In
`backend/app-config.json` (git-ignored) fill in:

| Variable | Value |
|---|---|
| `ZOHO_CLIENT_ID`, `ZOHO_CLIENT_SECRET`, `ZOHO_REFRESH_TOKEN` | Self Client values (README) |
| `C360_SESSION_SECRET` | the secret from step 1 |
| `C360_ALLOWED_ORIGINS` | keep the default; add your widget's origin if step 7 shows a CORS error |

Before deploying, run the tests: `cd backend && mvn test` (all must pass).

**Check the deploy** (replace `APP` with your AppSail URL):

```
curl -i APP/actuator/health                      # 200
curl -i APP/api/v1/tenants/60071740245/ui-config # 401 MISSING  <- proves the API is locked
```

## 6. Widget: point it at AppSail and upload

1. In `widget/app/widget.html` and `widget/app/setup.html`, replace `https://YOUR-APPSAIL-URL` with the AppSail URL.
2. Package: `zet init` (Zoho CRM), copy `widget/app/*` into the generated `app/` folder, `zet pack`.
3. Setup → Developer Hub → Widgets → Create: hosting **Zoho**, upload the zip, index page `/widget.html`.
4. Create a second widget from the same zip with index page `/setup.html` and add it as a **Web Tab**
   named "Customer 360 setup" (admins only).
5. Contacts → open any contact → add the first widget as a **Related List** (or a custom button).

## 7. Run the Phase 0 checks

| # | Check | How | Pass when |
|---|---|---|---|
| 1 | Widget loads | Open a Contact | The panel appears (it may say "isn't set up yet") |
| 2 | Session issued | Browser dev tools → Network | A call to AppSail carries `Authorization: Bearer ...` |
| 3 | Setup works for admins only | Open "Customer 360 setup" as Administrator → Scan → Approve | Proposal shown, status APPROVED |
|   |  | Same page as a non-admin user | "Only CRM administrators can run Customer 360 setup." |
| 4 | 360 view renders | Reopen the Contact | Profile, holdings and timeline panels show data |
| 5 | API is locked | `curl` without a token (step 5) | 401 |

If check 1 or 2 fails with a CORS error, copy the `Origin` header from the failing request in the Network tab,
add it to `C360_ALLOWED_ORIGINS` and redeploy.

## What Phase 0 does not cover yet

- Packs are stored in memory, so a restart needs a new scan and approve (Catalyst NoSQL is next).
- CRM data is still read with one org-level token, so CRM field and record permissions are not applied per
  user (HLD decision D3, next phase).
- One secret for one org; per-org secrets and per-org OAuth come with multi-tenant onboarding.
