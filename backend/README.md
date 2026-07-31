# MoonVPN Freedom backend

The backend is authoritative for free-device claims, Plus entitlements,
payment verification and encrypted managed-server records. It must only be
published behind HTTPS.

Required secrets are generated on the server and stored in
`/etc/moonvpn-backend/backend.env` with mode `0600`. Never commit that file.

Production free claims fail closed until Google Play Integrity is configured.
`MOONVPN_ALLOW_TEST_INTEGRITY=true` is intended only for isolated local tests.

The service listens on `127.0.0.1:9080`; a TLS reverse proxy is required for
Android clients.
