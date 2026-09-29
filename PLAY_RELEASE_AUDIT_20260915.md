# MoonGate release audit — 2026-09-15

This is a source and configuration review, not a Play Console approval or a penetration test. No application or server runtime code was changed during this review.

## Findings

1. **Digital in-app purchases:** Plus is sold through a TON wallet in `PlusPaymentRoute.kt`. A Play-distributed build needs Google Play Billing for access to in-app features, unless an applicable enrolled regional program permits another method. The server/domain store needs a separate SKU-by-SKU policy review. Keep a Play-specific payment flow distinct from direct-distribution builds.
2. **Account deletion:** `AccountLoginScreen.kt` creates user accounts. Only an administrator can delete users through `/v1/admin/users/{user_id}`; there is no self-service in-app deletion path or corresponding public web path. Deletion must also handle related orders, licences, payment references and server records according to a documented retention policy. The present administrator deletion detaches orders but leaves their email field and may conflict with `plus_payments` references.
3. **VPN declaration and disclosures:** `AndroidManifest.xml` declares `VpnService`. The Play Console VpnService declaration, accurate listing, user-facing disclosure/consent demonstration and Data safety answers are required. `PLAY_RELEASE_CHECKLIST.md` and website FAQ/disclaimer still say the app does not tunnel traffic; these statements are obsolete and must be corrected before publication.
4. **Privacy policy:** The website has a privacy page, but the Android app has no discoverable in-app privacy-policy link. The current privacy page does not describe the built-in VPN feature or any new support-message retention. Its data map and wording need verification before publishing revised legal copy.
5. **Registration mismatch:** Production backend registration defaults to returning an email-verification-pending response. `AuthService.register()` assumes every successful response includes an account token; the Android registration screen has no code-entry/resend path. This prevents a normal verified signup unless backend verification is disabled.
6. **Authentication abuse controls:** Email verification has resend and attempt limits. Account login and registration do not show equivalent per-account/IP throttling in `backend/moonvpn_backend/main.py`; add rate limiting and operational monitoring before a broad release.
7. **Release checks:** `app/build.gradle.kts` targets API 36 and has release minification. `lint.abortOnError` is false, so lint warnings cannot gate a release. The local `lintRelease` attempt reached release Kotlin compilation but could not resolve `com.android.tools.lint:lint-gradle:32.3.1`; lint findings remain unknown. A signed AAB and Play internal-test run were not produced in this review.

## Checks that passed at source level

- No explicit code-generation/provenance labels were found in Android source, resources or bundled Mirza assets using a focused text search. Telegram bot terminology denotes product functionality and should not be removed as provenance text.
- `AndroidManifest.xml` disables backup and cleartext traffic; the VPN service is not exported. Only the launcher activity is exported.
- `network_security_config.xml` rejects cleartext traffic. Backend base URL is HTTPS.
- Account session storage uses Android Keystore AES-GCM. SSH connections use a stored known-hosts file and reject a changed key after first use.
- No Android `Log.*`, `printStackTrace`, permissive trust manager, or production credential literals were found in the inspected source paths. These checks do not cover dependencies, deployed infrastructure or runtime behavior.

## In-app support conversation

A private, authenticated support thread is a better user experience than launching an email client. It should be introduced as a separate feature with: per-user authorization, an owner inbox, bounded message length and send rate, safe attachment handling if attachments are added, retention/deletion controls, and privacy-policy/Data safety updates. Email should remain available for account verification and as an external recovery/support fallback; replacing that mechanism with chat would lock out users who cannot sign in.

## Release gate

Do not describe the current build as Play-ready until findings 1–4 are addressed, registration is verified end-to-end, lint can run, and the Play Console declarations and signed AAB are checked through internal testing.

## Local progress — 2026-09-16

- Android registration now handles the verification-pending response, code entry and resend; backend verification smoke tests and Android debug build pass. Production still needs the matching backend deployment and a live email-delivery test.
- Backend account-level login and signup limits are persisted as keyed identifier hashes. Tests cover HTTP 429, but network/IP-level controls and operational monitoring remain open.
- An in-app VPN traffic disclosure requires affirmative consent before Android VPN permission; website VPN descriptions and privacy details were corrected locally. Play Console declaration, listing, Data safety and a real-device review video remain open.
- A privacy link, account-deletion-request link and authenticated support conversation were added to the Android app. Matching website pages and support APIs pass local tests, but are not live. Manual deletion fulfillment, retention rules and support-message retention still need an approved operational policy.
- Plus purchasing still uses a TON wallet, not Google Play Billing. No Play release or signed AAB should be submitted yet.
- `lintDebug` is not verified: local Gradle dependency resolution cannot fetch required AndroidX test artifacts. Debug unit tests, APK assembly, backend tests and Astro build pass.
- The live domain currently returns nginx 403 for `/`, `/index.html` and `/privacy.html`, while `/v1/store/server-plans` remains accessible with the old 30% server fee. The site/backend cannot be described as aligned with the local app until the server deployment and static-root access are checked.
- A new authenticated account-deletion-request queue records a pending request idempotently and exposes the queue only to the owner. It is a request pathway, not the deletion process itself; payment/order retention and actual data removal remain release blockers.
