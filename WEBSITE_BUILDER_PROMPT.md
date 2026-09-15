# Prompt for the MoonGate website builder

Create a production-ready, responsive bilingual website for an Android application named **MoonGate**. Persian is the default language (`fa`, RTL) and English is the secondary language (`en`, LTR). The production domain is **https://moongate.digshop.org**.

MoonGate is a guided server-management application. It helps users securely save VPS details, check SSH connectivity, install and deliver supported management panels, resume interrupted operations, manage backups, add and verify Swap, inspect configurations, and optionally configure direct/Relay connection paths. Do not describe it as a one-click VPN or promise censorship bypass, guaranteed uptime, or guaranteed speed. Do not invent download counts, reviews, partners, prices, or security certifications.

## Visual direction

- Premium, calm, modern infrastructure/security aesthetic; avoid generic hacker imagery.
- Use the app palette: background `#0F172A`, surfaces `#1E293B` and `#334155`, accent cyan `#06B6D4`, success `#10B981`, warning/gold `#F59E0B`, error `#EF4444`, with restrained purple highlights.
- Design mobile-first, then tablet and desktop. Use excellent Persian typography, correct RTL/LTR switching, generous spacing, subtle motion, and visible keyboard focus.
- Create a simple MoonGate wordmark treatment and an abstract “gateway/moon/network” hero graphic in CSS/SVG. Do not copy third-party logos.

## Required pages and sections

1. Home: hero, concise product value, supported workflows, safety/resume concept, screenshots area, primary download CTA, and status/support links.
2. Features: saved servers, secure local credentials, guided installations, resumable steps, backup tools, Swap management, configuration checks, Main/Relay organization, and delivery verification.
3. Download: current Android build card with version, file size, SHA-256, release notes, minimum Android version, and a disabled/clearly labeled placeholder until a real APK URL is provided. Never fabricate an APK URL.
4. Pricing: Free and Plus comparison driven by editable data. If final prices are unavailable, show “Coming soon / به‌زودی” rather than invented numbers.
5. Account: register, login, logout, session state, and a private dashboard for entitlement and saved managed-server records. Never display stored server passwords or tokens.
6. Documentation/FAQ: prerequisites, DNS preparation, safe installation, interrupted connection/resume behavior, backup guidance, and troubleshooting.
7. Privacy, Terms, Contact/Support, and Service Status.

## Existing backend integration

Use same-origin HTTPS requests only. The backend already provides:

- `GET /health`
- `POST /v1/auth/register`
- `POST /v1/auth/login`
- authenticated managed-server endpoints under `/v1/servers`
- `GET /v1/store/server-plans`
- order creation/verification endpoints under `/v1/store/orders`
- Plus verification at `/v1/plus/verify`

First inspect the live OpenAPI schema or the repository backend models before writing request payloads; do not guess field names. Keep authentication tokens out of URLs and logs. Use secure, HTTP-only same-site cookies if supported by the backend; otherwise keep bearer tokens in memory where possible, never in analytics or page source. Show clear Persian and English errors without leaking backend details.

## Security and deployment constraints

- No secrets, SSH credentials, bot tokens, private keys, server passwords, or `.env` values in client code, commits, screenshots, logs, or generated documentation.
- Add CSP, HSTS (after HTTPS is confirmed), secure headers, CSRF protection for cookie-based flows, rate-limit-friendly forms, input validation, and accessible error states.
- The backend listens privately on `127.0.0.1:9080`. Prepare the site for an isolated reverse-proxy virtual host for `moongate.digshop.org`; do not modify or replace any existing panel virtual host.
- DNS/TLS activation is a separate deployment step. Do not claim production availability until the A/AAAA records and certificate are verified.
- Add SEO metadata, Open Graph cards, sitemap, robots.txt, structured software-application data using only verified facts, and a privacy-friendly analytics placeholder disabled by default.
- Target Lighthouse scores of at least 90 for performance, accessibility, best practices, and SEO on mobile.

## Deliverables

- Complete source code with reusable components and locale dictionaries; avoid duplicated Persian/English page markup.
- `.env.example` containing names only, never real values.
- A short README with local development, tests, build, and isolated deployment steps.
- Automated checks for RTL rendering, responsive navigation, keyboard access, auth form validation, API failure states, and broken links.
- A deployment checklist that explicitly verifies DNS, TLS, `/health`, account registration/login, privacy/terms links, and APK checksum before launch.

Before implementing, present a compact sitemap and two hero-layout options. Then implement the selected/default option without changing the MoonGate Android application or any server panel configuration.
