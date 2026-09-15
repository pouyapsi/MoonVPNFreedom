from __future__ import annotations

import html
import os

from fastapi import APIRouter
from fastapi.responses import HTMLResponse


router = APIRouter(include_in_schema=False)


def builtin_site_enabled() -> bool:
    """
    Whether this module's inline pages should be mounted.

    The Astro site in `website/` is now the public face: nginx serves `dist` at
    `/` and proxies only `/v1/*` and `/health` to this process, so these pages
    would be shadowed there anyway. They are kept for a deployment without the
    static site (and for reaching the backend directly), but stay off by default
    so `/` and `/privacy` have exactly one owner.

    Set MOONGATE_SERVE_BUILTIN_SITE=true to mount them again.
    """
    return os.getenv("MOONGATE_SERVE_BUILTIN_SITE", "false").strip().lower() == "true"


def _page(title: str, body: str) -> HTMLResponse:
    support_email = html.escape(
        os.getenv("MOONGATE_SUPPORT_EMAIL", "moonvpnmanager@outlook.com")
    )
    document = f"""<!doctype html>
<html lang="en" dir="ltr">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width,initial-scale=1">
  <meta name="theme-color" content="#6f4cff">
  <title>{html.escape(title)} · MoonGate</title>
  <style>
    :root {{ color-scheme: dark; font-family: Inter, system-ui, sans-serif; }}
    body {{ margin:0; min-height:100vh; color:#f7f4ff; background:#090816;
      background-image:radial-gradient(circle at 15% 10%,#4f2ebc55,transparent 34%),
      radial-gradient(circle at 85% 85%,#7357ff44,transparent 35%); }}
    main {{ width:min(920px,calc(100% - 40px)); margin:auto; padding:72px 0; }}
    nav {{ display:flex; align-items:center; justify-content:space-between; gap:16px; }}
    .brand {{ font-size:1.35rem; font-weight:800; letter-spacing:.03em; }}
    nav a, footer a {{ color:#cbbdff; text-decoration:none; margin-left:18px; }}
    .hero {{ padding:92px 0 56px; }}
    h1 {{ max-width:760px; margin:0 0 18px; font-size:clamp(2.5rem,7vw,5.6rem);
      line-height:.96; letter-spacing:-.055em; }}
    p {{ color:#c7c2d8; font-size:1.08rem; line-height:1.8; }}
    .lead {{ max-width:680px; font-size:1.22rem; }}
    .grid {{ display:grid; grid-template-columns:repeat(auto-fit,minmax(220px,1fr)); gap:16px; }}
    .card {{ border:1px solid #ffffff18; border-radius:22px; padding:24px;
      background:#ffffff0a; backdrop-filter:blur(12px); }}
    .card h2 {{ margin:0 0 8px; font-size:1.05rem; }}
    footer {{ margin-top:72px; padding-top:24px; border-top:1px solid #ffffff18;
      display:flex; justify-content:space-between; flex-wrap:wrap; gap:14px; color:#8f899f; }}
    .fa {{ direction:rtl; text-align:right; margin-top:34px; padding:22px;
      border-right:3px solid #8f73ff; background:#ffffff08; border-radius:14px; }}
  </style>
</head>
<body><main>
  <nav><div class="brand">MoonGate</div><div><a href="/privacy">Privacy</a><a href="mailto:{support_email}">Support</a></div></nav>
  {body}
  <footer><span>© MoonGate</span><span><a href="/health">Service status</a><a href="mailto:{support_email}">{support_email}</a></span></footer>
</main></body></html>"""
    return HTMLResponse(document, headers={"Cache-Control": "public, max-age=300"})


@router.get("/", response_class=HTMLResponse)
def home() -> HTMLResponse:
    return _page(
        "Smart server and panel management",
        """<section class="hero">
  <h1>Your servers.<br>Your gateway.</h1>
  <p class="lead">MoonGate brings secure server setup, panel delivery, backups,
  Relay routing and configuration checks into one guided Android experience.</p>
</section>
<section class="grid">
  <article class="card"><h2>Guided setup</h2><p>Repeatable, resumable installation with explicit safety checks.</p></article>
  <article class="card"><h2>Server control</h2><p>Manage saved servers, backups, routes and essential health checks.</p></article>
  <article class="card"><h2>Private by design</h2><p>Credentials remain encrypted and sensitive operations require authentication.</p></article>
</section>
<section class="fa"><strong>MoonGate</strong><p>مدیریت هوشمند سرور، پنل، پشتیبان‌گیری و مسیرهای اتصال در یک برنامه.</p></section>""",
    )


@router.get("/privacy", response_class=HTMLResponse)
def privacy() -> HTMLResponse:
    return _page(
        "Privacy",
        """<section class="hero"><h1>Privacy, without ambiguity.</h1>
  <p class="lead">MoonGate stores only the account, entitlement, order and encrypted
  managed-server records required to provide its features. Server credentials are
  encrypted before storage and are never displayed publicly.</p></section>
<section class="grid">
  <article class="card"><h2>Account data</h2><p>Email address, username and a one-way password hash.</p></article>
  <article class="card"><h2>Managed servers</h2><p>Encrypted connection records accessible only to the authenticated owner.</p></article>
  <article class="card"><h2>Payments</h2><p>Order identifiers and public blockchain transaction references used for verification.</p></article>
</section>""",
    )
