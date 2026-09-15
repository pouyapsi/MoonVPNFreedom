# MoonGate internal VPN automatic tuner — 2026-09-08

## Delivered behavior

- The user enters one HTTPS subscription URL or subscription text; no node-by-node selection is shown.
- Every candidate is checked three times for reachability, delay and verified exit IP.
- The shortlist preserves different inbound/transport methods and keeps a relay fallback when available.
- Up to four methods receive bounded real-VPN HTTPS download, upload, latency, jitter and loss screening.
- The winning method receives separate client trials: MTU 1280/1360/1420, MUX off, and MUX 4 only on compatible transports. gRPC/XHTTP are never given an extra MUX layer.
- TCP keep-alive timing is adjusted only inside measured client profiles. TLS fragmentation/dialerProxy is not enabled automatically because upstream warns that incorrect chaining can loop or break DNS/routing.
- A larger confirmation test is required before the winner remains connected.
- The full automatic workflow is data-bounded for mobile networks: calculated payload maximum is about 7.05 MiB for direct and 8.11 MiB for relay. Small TLS, trace, latency and protocol overhead is not included, so the UI communicates an approximate 5–10 MB total.
- A good direct path is preferred when it is within 12 score points of relay. Direct/relay identity uses the observed VPN exit IP.
- BBR/FQ is then measured with the existing snapshot/verify/rollback workflow. Direct tunes the main server; relay tunes relay and main legs separately using end-to-end evidence.

## Engine and compliance

- Official XTLS libXray: v26.7.28 (`Xray-core v26.7.28`).
- Source release SHA-256: `28b7dc9d6cc8455fcca5cbd56e387003a7bfb558128651a64899dc3a8ccff666`.
- ARM64-only local AAR: `app/libs/libXray-v26.7.28-arm64.aar`.
- AAR SHA-256: `44DC113EEB4B17F9F459FB5B5B8843E47ECE55390CA6C88E4D3AC4D0F8E476B3`.
- MPL-2.0/MIT licenses and a source notice are packaged under `app/src/main/assets/licenses`.
- References: <https://github.com/XTLS/libXray/releases/tag/v26.7.28>, <https://xtls.github.io/en/config/outbound.html>, <https://xtls.github.io/en/config/transports/sockopt.html>, <https://xtls.github.io/en/config/transports/grpc.html>.

## Verification and artifact

- Kotlin clean compilation, `assembleDebug`, and all 115 JVM unit tests passed (0 failures).
- APK signature verification passed with debug v1/v2 signatures.
- Zip alignment verification passed, including 16 KiB native-library alignment.
- Manifest contains the protected non-exported `VpnService`, foreground-service declarations and notification permission.
- APK contains only ARM64 native libraries to keep it smaller.
- APK: `MoonGate-low-data-security-audited-20260908-005546-debug.apk`
- Size: `63,578,649` bytes.
- SHA-256: `DC60502CFC2FA78B4F1BA065E956D92143CA174B11D3B257D3BB8F5F87144A2D`.

## Security audit

- Source and final DEX scans found no supplied owner credentials, Telegram bot token, local Plus bypass marker, or user-instruction phrases.
- The client-side permanent Plus login was removed. Owner access now uses the HTTPS backend account only.
- Account sessions and license state use AES-256-GCM with Android Keystore keys; legacy plaintext preferences are migrated and cleared.
- SSH now uses hashed trust-on-first-use host-key pinning, rejects subsequent key changes, and excludes `ssh-rsa`, SHA-1 KEX/MAC and CBC ciphers.
- Visible installation logs redact passwords, tokens, secrets, Bearer values, proxy URIs and URL user-info.
- Cleartext traffic and Android backup remain disabled. Only MainActivity is exported; the VPN service is non-exported and protected with `BIND_VPN_SERVICE`.
- Compose Preview/Test activities were removed from the installable Debug APK, reducing its size and exported surface.
- OSV returned zero advisories for the checked direct/security-sensitive Maven dependency versions.
- This artifact is signed with the Android debug certificate and is intended for device testing. A private release keystore and a minified Release build remain mandatory before public distribution.

## Device test still required

No Android/ADB device was connected to this computer. Install the APK on a modern ARM64 phone, open Configuration Check, choose the built-in automatic VPN, enter the selected server's subscription, approve VPN/notification access, and leave the screen open through the approximately 5–10 MB test. Verify that the final report shows method, profile, direct/relay route and BBR/FQ result while the VPN remains connected.

## Device import correction — 2026-09-08

The first phone run exposed a native-boundary mismatch before any benchmark
started. Bundled libXray v26.7.28 accepts Invoke API version 1, returns the
converted Xray configuration directly in `data`, expects `configPath` entries in
`pingBatch`, and starts an in-memory configuration through `runXrayFromJson`
with `configJSON`. The Android bridge had used incompatible names/version and
therefore discarded every otherwise valid subscription candidate.

The four contract points are now centralized in the small `LibXrayContract.kt`
file. Candidate import accepts the current direct response and the older wrapped
response, latency trials use private temporary config files that are deleted in
`finally`, and the VPN service invokes the correct in-memory start method. The
corrected artifact is `MoonGate-libXray-contract-fix-20260908-082457-debug.apk`.
All 116 JVM tests passed; APK v1/v2 signature and 16 KiB zip alignment passed.

Android Lint could not start because this repository's configured `com.android.tools.lint:lint-gradle:32.3.1` artifact is unavailable from the configured repositories. This is a project-tooling dependency issue; compilation, tests, packaging, signing and alignment are successful.
