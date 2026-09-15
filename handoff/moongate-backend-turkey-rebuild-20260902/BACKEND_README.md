# MoonGate backend

The backend is authoritative for free-device claims, Plus entitlements,
payment verification and encrypted managed-server records. It must only be
published behind HTTPS.

Required secrets are generated on the server and stored in
`/etc/moongate-backend/backend.env` with mode `0600`. Never commit that file.

Production free claims fail closed until Google Play Integrity is configured.
`MOONVPN_ALLOW_TEST_INTEGRITY=true` is intended only for isolated local tests.

Account authentication uses PBKDF2 password hashes and signed server sessions.
Configure permanent Plus accounts only on the backend with
`MOONVPN_PERMANENT_PLUS_EMAILS`. An optional initial account can be created at
startup with `MOONVPN_OWNER_USERNAME` and `MOONVPN_OWNER_PASSWORD_HASH`; never
put an account password or password hash in the Android project.

The service listens on `127.0.0.1:9080`; a TLS reverse proxy is required for
Android clients. The production origin is `https://moongate.digshop.org`.

Legacy Android package names, environment-variable names and encryption AADs
remain unchanged so existing installations and encrypted records stay readable.
