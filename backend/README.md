# MoonGate backend

The backend is authoritative for accounts, email confirmation, free-device
claims, Plus entitlements, payment verification, published APK releases and
encrypted managed-server records. It must only be published behind HTTPS.

Required secrets are generated on the server and stored in
`/etc/moongate-backend/backend.env` with mode `0600`. Never commit that file.
`deploy/backend.env.example` lists every variable by **name only**.

The service listens on `127.0.0.1:9080`; a TLS reverse proxy is required.
`deploy/nginx-moongate.conf` is that proxy: it serves the static Astro build at
`/` and proxies `/v1/*` and `/health` to this process, so the site and the API
share one origin and no API URL is baked into the client bundle.

The production origin is `https://moongate.digshop.org`.

## Layout

| Path | Purpose |
| --- | --- |
| `moonvpn_backend/main.py` | All routes, the schema and its migrations |
| `moonvpn_backend/mailer.py` | Outbound mail over stdlib SMTP |
| `moonvpn_backend/payments.py` | Payment-method defaults and eligibility |
| `moonvpn_backend/moongate_site.py` | Legacy inline pages, off by default |
| `deploy/nginx-moongate.conf` | TLS host: static site plus API proxy |
| `deploy/backend.env.example` | Variable names, with no values |
| `tests/smoke_flow.py` | End-to-end check of the whole surface |

## Upgrading an existing installation

`initialize_database()` migrates in place at startup, so the only ordered steps
are the ones outside SQLite:

1. `pip install -r requirements.txt` — `python-multipart` is new and is required
   at import time by the APK upload route. Without it the process will not start.
2. Create the release directory, owned by the service account:
   `install -d -m 0750 -o moongate -g moongate /var/lib/moongate-backend/releases`
3. Add the `MOONGATE_SMTP_*` variables. Until `MOONGATE_SMTP_HOST` and
   `MOONGATE_SMTP_FROM` are both set, registration answers 503 and no new
   account can be created. For a temporary mail-free launch only, set
   `MOONGATE_REQUIRE_EMAIL_VERIFICATION=false`; new accounts then activate
   immediately. The secure default is `true`. See "Sending mail" below.
4. `systemctl restart moongate-backend`, then confirm `GET /health`.

At startup the schema gains `email_verifications`, `payment_methods` and
`app_releases`; `users` gains `role`, `email_verified_at` and `disabled_at`; and
`purchase_orders` gains `user_id`, `method_id`, `receipt_path`, `card_last4`,
`reference`, `reviewed_by`, `reviewed_at` and `admin_note`. Each `ALTER TABLE`
ignores only "duplicate column name", so a restart is safe to repeat.

Existing accounts are unaffected. On the one release that adds
`users.email_verified_at`, every row already in the table is back-filled as
confirmed from its `created_at`: those accounts were created before confirmation
existed and their owners never had a code to enter, so the alternative would lock
every current user out of an upgraded installation. Accounts created after the
upgrade must confirm normally unless the explicit temporary
`MOONGATE_REQUIRE_EMAIL_VERIFICATION=false` setting is present. Every address in
`MOONVPN_PERMANENT_PLUS_EMAILS`
is forced to `role='admin'`, confirmed and enabled at every startup, so a mail
outage can never lock the only administrator out.

## Accounts and roles

Passwords are PBKDF2-SHA256; sessions are HMAC-signed bearer tokens valid for 30
days. The admin role is read **from the database on every request**, never from
the token, so revoking it takes effect immediately.

Verification codes are stored as `HMAC-SHA256(TOKEN_KEY, "email:code")` — a copy
of the database yields no usable code, and a code cannot be replayed against a
different address. A code lives ten minutes, allows five attempts, and cannot be
re-sent more than once a minute.

`/v1/auth/login` answers 412 (not 403) for an unconfirmed address, so a client
can tell "confirm your email" apart from "this account is suspended" without
parsing the message. `/v1/auth/resend-code` gives the same answer whether or not
the address exists, so it cannot be used to enumerate accounts.

## Payment methods

Seven methods are seeded and every one can be switched on or off from the admin
panel. `requires_plus_days` and `kind` are policy, not settings: they are
re-applied at startup and are not editable through the API.

Card-to-card requires **183 days** of Plus tenure. This is enforced twice: the
method list omits the method entirely for an ineligible account, so its card
number is never sent, and the order endpoint re-checks before creating an order.
A buyer confirms a card transfer with the **last four digits** of the card and an
optional tracking number; nothing else about the card is stored.

`ir-gateway` is present but `GATEWAY_READY = False`, so it stays hidden until a
provider is connected.

## Releases

`POST /v1/admin/releases` accepts a multipart upload from an administrator only.
The file must end in `.apk` and begin with `PK`, is written under a generated
name (never the client's filename) into `MOONGATE_RELEASE_DIR`, and is cut off
at `MOONGATE_RELEASE_MAX_BYTES` while streaming. That directory is outside the
web root: nginx never serves it, and each download is streamed by this process
from a path it re-resolves and checks. SHA-256 is computed on the server; the
download page shows that value, so a checksum is never hand-entered.

## Sending mail

Set `MOONGATE_SMTP_HOST`, `MOONGATE_SMTP_PORT`, `MOONGATE_SMTP_USER`,
`MOONGATE_SMTP_PASSWORD`, `MOONGATE_SMTP_FROM` and `MOONGATE_SMTP_FROM_NAME`.
Use STARTTLS on port 587 (`MOONGATE_SMTP_STARTTLS=true`) or implicit TLS on 465
(`MOONGATE_SMTP_SSL=true`) — never both. Settings are read at call time, so a
correction takes effect on the next message without a restart.

Sending as `no-reply@moongate.digshop.org` requires DNS records on the domain,
or the mail will be filed as spam or rejected outright. The records to add in
Cloudflare are in `deploy/dns-and-mail-fa.md`.

## Play Integrity

Production free-device claims fail closed until Play Integrity is configured.
`MOONVPN_ALLOW_TEST_INTEGRITY=true` is for isolated local tests only; with it
enabled, a free claim can be forged.

## Tests

```
python -m tests.smoke_flow
```

Runs the whole surface against an in-memory mail sink: registration issues no
session, a wrong code is refused, a used code cannot be replayed, card-to-card
is hidden until the tenure rule is met, a foreign order is invisible, approval
extends the expiry and mails the buyer, suspension blocks sign-in, an admin
cannot demote themselves, and an upload round-trips while a non-APK is refused.

## Compatibility

Legacy Android package names, environment-variable names and encryption AADs
remain unchanged so existing installations and encrypted records stay readable.
`moongate_site.py` still contains the original inline `/` and `/privacy` pages
but is no longer mounted: the Astro site owns those paths. Set
`MOONGATE_SERVE_BUILTIN_SITE=true` to mount them in a deployment that has no
static site.
