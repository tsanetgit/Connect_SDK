# Connect SDK Demo — User Guide

How to drive the demo app itself. For build/start/stop mechanics see the
[Runbook](RUNBOOK.md); this guide assumes the server is running at
http://localhost:8090 (or a tunneled/hosted URL).

> **Status note.** Everything below reflects the app as built. A full case
> lifecycle round trip is runtime-verified against **DEV** (2026-07-13, case
> #3472): identity, dashboard with direction split, partner search, dynamic
> form rendering, **create → approve → close** played from both sides of the
> collaboration using the loadtest UAT account pair. Items still marked
> *unverified* have not run against live data on the noted environment.

## 1. What this demonstrates

The demo tells the member integration story end-to-end on top of
`connect-library` (the Connect SDK): a member's engineer authenticates,
finds a partner company, fills the partner's own process form, submits a
collaboration request, and works the case through its lifecycle — without
ever leaving their (simulated) tooling. It exists to show prospective
members what the SDK gives them out of the box.

## 2. The header badge

The badge in the top-right corner is the connection truth:

| Badge | Meaning |
|---|---|
| Green — "Company — email" | Authenticated; shows who BETA thinks you are |
| Amber — "Not configured" | No credentials saved yet (Settings tab) |
| Amber — "Auth failed: Authentication Failed — …" | BETA rejected the credentials (HTTP 401). The SDK asks the API for RFC 7807 problem details and shows the API's own title and detail, so this is almost always a wrong username/password |

## 3. Settings — environments and credentials

The Settings tab shows one card per environment (**BETA** and **DEV**). Each
card holds that environment's credentials; the highlighted card is the
**active** environment, and the header chip always shows which one you're on.

1. Enter the member username and password on an environment's card →
   **Save Credentials**
2. **Make Active** switches the whole app to that environment (dashboard,
   partner search, everything repoints; the badge re-authenticates)
3. The active environment persists across restarts

Each environment keeps an isolated credentials file (mode 600) and its own
SQLite cache under `~/.tsanet-demo-ui/` (ephemeral `/tmp` in the container),
so BETA and DEV data never mix. Passwords and secrets are never committed, logged, or
returned by the API — `GET /api/settings` reports only the username.
**Clear** wipes that environment's file.

### V2 receiver storage

Each environment's card also shows that environment's **V2 receiver storage**:
where files sent to the signed-in company land on the direct path. It reads the
platform's record through that environment's own credentials, so it appears
once the card has credentials saved.

- **What it shows:** the registered AWS S3 bucket (region, role, prefix) or
  Azure Blob container (storage account, tenant, prefix), and the last test's
  result and time. For S3 it also shows the **external ID** TSANet generated:
  give it to the AWS account's admin to add as the `sts:ExternalId` condition
  on the role's trust policy.
- **Test** asks the platform to check it can use the storage. A failed test
  shows the platform's reason.
- **Registering** (choose AWS S3 or Azure Blob, fill in the fields, **Save
  Storage**) replaces the company's whole configuration and resets its test
  result. It's **off by default**: the platform lets any API user of a company
  repoint its storage (`tsanetgit/Connect-API-Code#170`), so a hosted demo
  shouldn't make that one click away. Start the demo with
  `TSANET_DEMO_RECEIVER_STORAGE_EDITABLE=true` (or
  `tsanet.demo.receiver-storage-editable=true`) to turn it on. When it's off,
  the demo's register endpoint refuses with a 403, not just a hidden button.

<!-- PROVISIONAL(tsanetgit/Connect-API-Code#170): the platform answers 404 both for no storage configuration and for one it doesn't show through these endpoints (today a MongoDB one); #170's 2026-10-05 comment asks the read to tell them apart. Once it does, this says which. -->

The storage calls need the V2 endpoints and tables on the environment's
platform (`tsanetgit/Connect-API-Code#184`). Until an environment has them,
its card may read "No storage shown", because a missing endpoint also
answers 404, and Save or Test shows the platform's error. The card reads the
same for a company whose configuration the platform doesn't show through
these endpoints (today, a MongoDB one; `tsanetgit/Connect-API-Code#170`), and
Save replaces it.

When the app is deployed with the gate enabled
(`TSANET_DEMO_AUTH_PASSWORD` set), the demo shows a sign-in page before anything else
and asks for the gate login. That gate protects the demo itself and is
unrelated to the BETA member credentials entered inside it. Once you are signed in, the header shows
**Log out** with the login you used: it ends the sign-in in that browser, and the demo asks for a
login again. A sign-in also ends after 8 hours with no request, and when the demo is restarted or
redeployed. The demo is protected
against cross-site requests whether or not the gate is on: every mutating call must
carry a token from the `XSRF-TOKEN` cookie as an `X-XSRF-TOKEN` header, which the page
does for you, so another site can't act through a browser holding the login. A refused
call shows a message asking you to reload the page. A script that drives the demo's API
has to do the same: read the cookie from any `GET`, then send it back with the header. Without
them, its mutating call answers `403` before the gate is checked, even with no login. It has to be the header: the
`_csrf` form parameter isn't read. With the gate on, `/healthz` and the public-key path are open to a plain `GET` only. A script
signs in by sending the gate login as HTTP Basic with every request, as `curl -u` does. The demo never asks for
it with a Basic challenge, so a client that waits to be asked gets a `401`; the script gets no session. The operator can
also configure a second gate login for guests (`TSANET_DEMO_AUTH_GUEST_USER` and
`TSANET_DEMO_AUTH_GUEST_PASSWORD`); it opens the same demo with the same rights, except that a guest login has a
lower upload limit: 1 GB by default (`TSANET_DEMO_AUTH_GUEST_MAX_UPLOAD_BYTES`), against the operator's 20 GB. A guest's `POST`, `PUT` or
`PATCH` must declare a `Content-Length`, and any request's `Content-Length` must be no greater than that: over it answers `413`, and a chunked request or a missing length answers `411`. The page always passes. A guest
sees whatever member credentials are currently stored and, unless the
operator has locked them, can change them. With `TSANET_DEMO_CREDENTIALS_LOCKED`
set, each environment card shows who the demo is signed in as, with the Make Active
button on the other environments; saving or clearing credentials is refused, and the
receiver-storage section is unaffected. The lock covers the operator's E2EE partner keys too
(the workspace the operator and guest logins share): the
card lists the table and the demo's JWKS URL read-only, with no Add / Replace form and
no Remove buttons, and the add and remove endpoints refuse. A configured workspace can still
add and remove its own partner keys. On a locked hosted demo the
pilot's keys arrive through `TSANET_DEMO_E2EE_PARTNERS_BETA` and `_DEV` (RUNBOOK §6), or for a configured workspace through its own entry in `TSANET_DEMO_WORKSPACES`. When the operator has also seeded both environments
(see the RUNBOOK), the hosted demo comes up already signed in on each, so a visitor only
ever switches environments. Hand the guest login to
people you would hand the demo to, not as a per-person account.

When several member teams use one hosted demo, the operator can give each team a **workspace**
(`TSANET_DEMO_WORKSPACES`, RUNBOOK §6). A workspace has its own gate login. Behind that login it has
its own member sign-in for each environment, its own Dashboard, its own active environment and its
own E2EE partner table:

- Each workspace is signed in to Connect as its own member company, so its Dashboard lists that
  company's cases and nobody else's. Connect decides that, not the demo.
- Switching environments, or changing the partner table where it isn't locked, changes one workspace
  and no other.
- An upload's progress can be read only from the workspace that started it.
- The operator login opens the operator's own workspace, and so does the guest login when one is
  configured.
- A workspace login has the guest's upload limit, with the same rules for `Content-Length`.
- `TSANET_DEMO_CREDENTIALS_LOCKED` is one setting for the whole demo: it locks every workspace's
  credentials, and the operator's partner table; a configured workspace can still edit its own.

To move from one workspace to another, use **Log out** in the header and sign in with the other
workspace's login. A browser holds one sign-in for the demo at a time, in all its tabs: to have two
workspaces open at once, use a private window or a separate browser profile.

### E2EE partner keys

When the demo holds its own end-to-end encryption keys (the operator set
`TSANET_DEMO_E2EE_PRIVATE_JWKS`, see the [Runbook](RUNBOOK.md) §6), each
environment's card also shows an **E2EE partner keys** panel. Without keys the
panel, the checkboxes and the chips below do not appear and the demo behaves
exactly as before.

- **The demo's own public keys** are published at `/.well-known/jwks.json` on
  the demo's URL, outside the login; the panel shows the full URL to give a
  partner so its key fetcher can pin it.
- **Partner table:** one entry per partner company id, for the companies you will
  exchange encrypted cases with. An entry is either a **JWKS URL** (https only; the
  demo fetches and caches it) or a **pasted public JWKS** (the JSON text of the
  partner's public keys, for a partner that hardcodes its keys instead of
  publishing them). A pasted set that holds a private key is refused. **Add /
  Replace** writes the entry for that company id; **Remove** deletes it.
- The table is kept per environment next to that environment's credentials,
  so on the hosted demo it is lost on redeploy like the credentials. The
  operator's seed restores it at startup: a variable for the operator's workspace, and for a
  configured workspace its entry in `TSANET_DEMO_WORKSPACES` (Runbook §6). With
  `TSANET_DEMO_CREDENTIALS_LOCKED` set the operator's table is read-only on the card and
  the seed is its only source; a configured workspace's table stays editable, and a
  redeploy drops what was added there.
- The demo's own company is never in the table: its keys come from its own set.

## 4. Dashboard — collaboration cases

Lists every case visible to your member account, newest activity first.

- **Direction chips**: *outbound* = submitted by your company; *inbound* =
  received from a partner. Computed by comparing each case's companies with
  the identity in the badge. The dropdown filters by direction.
- An `encrypted` case shows a lock chip, **Encrypted**, in place of its summary
  (when the demo holds keys). The list does not verify; opening the case does.
- Click any row to open the case detail view.

## 5. New Collaboration — partner search and the dynamic form

The heart of the demo:

1. **Find a Partner** — search the member directory by name. Results show
   company, department, and (where routing dictates) a specific process form.
2. **Select** — the app fetches that partner's *configured process form* live
   from BETA and renders it: sections, required markers, and field types
   (text, dropdown, date, textarea) exactly as the partner defined them.
3. Fill the standard fields (internal case number, summary, description) plus
   the partner's custom fields, then **Submit Collaboration Request**.
4. On success you get the new case id + a link straight into the case detail.

**Encrypt (E2EE)** appears above the submit button when the demo holds its own
keys. It is pre-checked when the selected partner's company has an entry in the
active environment's partner table, unchecked otherwise, and the line under it
says which. Checked, the summary, description and every custom-field value are
encrypted for that partner and signed before the SDK sends them; the case goes
out with `encrypted: true` and a manifest. Checked for a partner with no key
entry is a 400 naming the company id, never a plaintext send; so is a plaintext
that breaks the form's rules (a required field without a value, a summary over
500 characters), with the module's message. Asking to encrypt while the demo holds
no keys is a 403; the page never offers it then.

*Verified on DEV (2026-07-13):* partner search, form rendering (sections,
required markers, text fields), and submit-through-to-created-case, all
confirmed live. *Still unverified:* dropdown-option formatting
(newline-delimited first, comma fallback) — no select-type field has been
seen live yet — and everything on BETA. If a field renders as the wrong
input type, that's a one-line mapping fix — report it.

## 6. Case detail — lifecycle, notes, attachments

Opens from the Dashboard or after creating a case.

- **Summary grid** — status, direction, both companies, timestamps, case token.
- **Actions** — contextual by direction:
  - *Inbound* (you are the receiver): **Approve** (with engineer contact +
    next steps), **Reject** (with reason), **Request Info**
  - *Outbound* (you submitted): **Respond to Info Request**, **Close Case**
  - Always: **Add Note** (summary, description, priority, and **Encrypt (E2EE)**
    when the demo holds keys, pre-checked on an encrypted case: the note is
    encrypted for the case's other party)
  
  The demo deliberately does not second-guess which actions the case's current
  state allows — the API is the authority, and its validation errors surface
  in the status line. *All lifecycle actions verified live on DEV (cases
  #3472 and #3474, 2026-07-13): approve, reject, request-info, respond-info,
  close, and add-note.*

  The state machine as observed live:

  ```
  OPEN ──approve──▶ ACCEPTED ──close──▶ CLOSED   (terminal)
   │
   ├─reject──▶ REJECTED                          (terminal — close is invalid)
   │
   └─request-info──▶ INFORMATION ──respond-info──▶ (stays INFORMATION;
        receiver must still approve/reject — close is invalid while pending)
  ```

  Invalid transitions come back as a 4xx problem-details answer, shown as the
  API's title and detail, e.g. `Unprocessable Entity — INFORMATION cases cannot
  be closed.` — that's the business contract enforcing itself. (The API's legacy
  500 with a `{"message"}` body appears only to clients that do not send the
  `application/problem+json` Accept header; the SDK does, and classifies a legacy
  body by its content if one ever arrives.)
- **E2EE chip** — when the demo holds keys, every `encrypted` record is
  verified as a stored read when the case opens (signature, binding and digests;
  not freshness, since there is no webhook receiver) and shows a chip next to the
  status: **Verified (E2EE)**, with the decrypted summary, description and
  custom-field values in place of the ciphertext and the ciphertext behind a
  *Ciphertext as stored* disclosure for the interop check; **Refused at
  `<step>`: `<field>`**, which shows the step and field and never a value; or
  **Encrypted, cannot verify**, when the demo holds keys but could not build its
  profile for this session (reload), or could not fetch or use the sending
  company's public keys (reload, or check its key entry); an **E2EE** row under
  the summary grid gives the reason. A refused record shows its reason the same way, and a refused
  or unverifiable note shows it as the note's body. A record not marked
  `encrypted` is plaintext and gets no chip. Notes get the same chip per item.
  With no keys the demo renders the record as the API returned it, with no chip
  and no dashboard lock: the issue's "unchanged when unset" rule was chosen over
  its "the chip says the demo cannot verify" line for that case.
- **Notes Timeline** and **Response History** — the full conversation and
  every engineer response on the case. System-generated notes (e.g.
  "Case accepted.") arrive as HTML; the demo renders them formatted through a
  strict allowlist sanitizer, never as raw markup.
- **Attachments** — *Load Config* shows the case's attachment configuration;
  when the partner supports it, the upload form forwards files to the case.
  *(Unverified against live BETA.)*
- **Direct delivery (V2)** — *Deliver directly (V2)* sends one file straight into
  the partner's store, with live progress (mode, parts, bytes), and shows the grant
  as the platform recorded it (completed, or the failure). Only the case's submitting
  company can deliver. It needs an environment that serves the Attachment Grants
  endpoints; where they aren't deployed, the grant step fails.

Engineer emails in action forms must be on your member company's registered
domain — the API rejects others (business rule, not a demo bug).

## 7. Webhooks

Manage the member account's webhook subscriptions:

- List subscriptions with active state; **Deliveries** shows the recent
  delivery log per subscription (event, HTTP status, attempt, success).
- **New Subscription** — callback URL + comma-separated event types.
- **Delete** removes a subscription (confirmation prompt).

Note: inbound webhook *receiving* is not part of this demo — it lists and
manages subscriptions and shows TSANet's delivery attempts outward.

## 8. Troubleshooting

| Symptom | Cause / action |
|---|---|
| Everything says "BETA credentials not configured" | No credentials saved — Settings tab |
| Badge: "Auth failed: Authentication Failed — …" | Wrong BETA credentials (HTTP 401 problem details) |
| Actions fail with "<title> — <detail>" | Upstream validation: wrong case state, off-domain engineer email. The API's problem-details title and detail are shown; a legacy `{"message"}` body is classified and shown the same way |
| Case list loads but partner search errors | Partner search requires a valid session — re-check the badge first |
| Build fails: `cannot find symbol … WebhooksApi` | Sibling `Connect-API-Code` checkout is on the wrong branch: use the one that matches this repo's branch, `beta` for `main`, `develop` for `develop` |
| Startup fails: "base URL must use https" | An environment's `api-base-url` is plain http. Fix the URL; `tsanet.demo.allow-insecure-http=true` is for a local mock only |

## 9. What the demo intentionally does not do

- No inbound webhook receiver (subscriptions management only)
- No per-person accounts: everyone who uses one gate login shares that workspace's
  member sign-in, SDK session and state. A browser's own session holds only which gate login it signed in with. Workspaces separate teams, not people
- No case assignment, SLA, or reporting views — outside the SDK's surface
- No first-receipt (`iat`, `jti`) checks on encrypted records: with no webhook receiver every record is a stored read, verified for signature, binding and digests only. No key rotation (one current key pair; replace the value and redeploy) and no key service (`SoftwareKeyOperations` holds the demo's own keys)

## 10. References

- Upstream SDK: `tsanetgit/Connect_SDK` (branch `main`)
- Transport contract: `tsanetgit/Connect-API-Code`
  `connect-core-api/src/main/resources/openapi.yaml` (branch `beta` for this repo's `main`, `develop` for `develop`)
- Business rules (case lifecycle validity): TSANet Connect GitBook /
  Integration Guide — never inferred from the schema
