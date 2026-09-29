# MoonVPN Freedom — Play release checklist

## Required before production

- Create and verify the Play Console developer account.
- Reserve `com.moonvpn.freedom` and enable Play App Signing.
- Create/link a Google Cloud project and enable Play Integrity.
- Put the Cloud project number in a server-delivered or release-only config;
  never commit server credentials or Google service-account keys.
- Implement the production HTTPS backend for payment, licenses, free-plan
  expiry, protected operations, and VPS orders.
- Send a Play Integrity token and SHA-256 request hash with every protected
  backend request.
- On the backend, verify request hash, package name, certificate digest,
  version code, `PLAY_RECOGNIZED`, `LICENSED`, and the selected device verdict.
- Keep Plus and free-plan expiry authoritative on the backend. Never accept a
  locally edited clock, preference, APK flag, or transaction hash as proof.
- Enable Play automatic protection where available.
- Create the upload key outside the repository and store it securely. Do not
  commit keystores, passwords, or signing properties.
- Publish an Android App Bundle (`bundleRelease`), not a universal APK.

## Store and policy material

- Privacy policy URL and in-app privacy disclosure.
- Accurate Data safety form, including Play Integrity and any server/VPS order
  data.
- App access instructions for review if a reviewer needs a Plus test account.
- Content rating, target audience, screenshots, feature graphic, support email,
  and account/data deletion instructions where applicable.
- Complete the Play Console `VpnService` declaration for the built-in VPN,
  show the user disclosure and consent flow, and describe tunneling accurately
  in the listing, privacy policy, website and Data safety form.
- Provide an in-app and public web path for account deletion and associated
  data deletion, subject to a documented legal-retention exception.
- Use Google Play Billing for Plus and any other in-app digital purchases in
  the Play-distributed variant unless an enrolled exception applies.

## Release checks

- Verify the production HTTPS backend and email-verification flow end to end.
- Verify no SSH password, wallet secret, token, email, or transaction hash is
  written to logs, backups, crash reports, or analytics.
- Run unit, UI, lint, debug build, and release bundle tasks.
- Test through Play internal testing so Play signing and Integrity verdicts are
  exercised.
- Upload native debug symbols/mapping files produced by the release build.
