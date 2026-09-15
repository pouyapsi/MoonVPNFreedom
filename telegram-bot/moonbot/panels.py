"""
Panel provisioning — Marzban, PasarGuard and 3x-ui.

After a VPN order is paid, the bot mints a user on the panel with the duration and
traffic volume recorded on the product, then hands the buyer the subscription link
the panel generated. Nothing about the config is composed here: a hand-built
`vless://` string drifts from the panel's own settings the first time an inbound
changes, so the panel's own links are the only ones delivered.

The dialects match what the MoonGate installer already drives on these panels, so
a panel installed by the app works with no extra configuration:

  Marzban     POST /api/admin/token (form)  →  POST /api/user
              expire is unix seconds, data_limit is bytes, 0 = unlimited
  PasarGuard  POST /api/admin/token (form)  →  POST /api/user
              expire is an ISO timestamp, users join groups by id
  3x-ui       POST /login (form)            →  POST /panel/api/clients/add
              expiryTime is epoch milliseconds, totalGB is bytes

Inbounds, groups and inbound ids are discovered at provision time rather than
configured. One extra request per order buys an admin who never has to paste a
tag list, and a panel whose inbounds changed yesterday still provisions today.

Every failure raises `PanelError`. The caller keeps the order `paid` and asks an
admin to deliver by hand, so a panel outage never loses a payment.
"""
from __future__ import annotations

import base64
import json
import logging
import secrets
import sqlite3
import threading
import uuid
from datetime import datetime, timedelta, timezone
from typing import Any, NamedTuple

import requests

from . import vault
from .xui_auth import XuiAuth, XuiAuthError, login as xui_login

log = logging.getLogger("moonbot.panels")

KINDS: tuple[str, ...] = ("marzban", "pasarguard", "3x-ui")

KIND_LABELS: dict[str, str] = {
    "marzban": "Marzban",
    "pasarguard": "PasarGuard",
    "3x-ui": "3x-ui",
}

BYTES_PER_GB = 1024 ** 3
TIMEOUT = 25

# A panel token is good for far longer, but re-minting hourly costs one request
# and removes any question of a stale token surviving a password change.
TOKEN_TTL = timedelta(minutes=55)

_lock = threading.Lock()
_tokens: dict[str, tuple[str, datetime]] = {}


class PanelError(RuntimeError):
    """A provisioning failure. The message is safe to show an administrator."""


class Provisioned(NamedTuple):
    username: str
    subscription_url: str
    links: list[str]
    expires_at: datetime
    traffic_gb: int


# ---------------------------------------------------------------- schema


SCHEMA = """CREATE TABLE IF NOT EXISTS panels (
    id              TEXT PRIMARY KEY,
    kind            TEXT    NOT NULL,
    label           TEXT    NOT NULL DEFAULT '',
    base_url        TEXT    NOT NULL,
    username        TEXT    NOT NULL,
    password_sealed TEXT    NOT NULL,
    verify_tls      INTEGER NOT NULL DEFAULT 1,
    enabled         INTEGER NOT NULL DEFAULT 1,
    sort_order      INTEGER NOT NULL DEFAULT 100,
    last_ok_at      TEXT,
    last_error      TEXT    NOT NULL DEFAULT '',
    created_at      TEXT    NOT NULL,
    updated_at      TEXT    NOT NULL
)"""


def all_panels(connection: sqlite3.Connection) -> list[sqlite3.Row]:
    return connection.execute("SELECT * FROM panels ORDER BY sort_order, id").fetchall()


def panel_row(connection: sqlite3.Connection, panel_id: str) -> sqlite3.Row | None:
    return connection.execute("SELECT * FROM panels WHERE id=?", (panel_id.strip(),)).fetchone()


def usable_panels(connection: sqlite3.Connection) -> list[sqlite3.Row]:
    return [row for row in all_panels(connection) if row["enabled"]]


def resolve_panel(connection: sqlite3.Connection, preferred_id: str = "") -> sqlite3.Row | None:
    """
    Picks the panel for an order.

    A product may name one; otherwise the first enabled panel is used, so a
    single-panel deployment needs no per-product setting. A product naming a panel
    that is now disabled falls back rather than failing — the buyer paid.
    """
    if preferred_id:
        row = panel_row(connection, preferred_id)
        if row is not None and row["enabled"]:
            return row
    panels = usable_panels(connection)
    return panels[0] if panels else None


def register(
    connection: sqlite3.Connection,
    *,
    kind: str,
    base_url: str,
    username: str,
    password: str,
    label: str = "",
    verify_tls: bool = True,
) -> str:
    """
    Stores a panel. The password is sealed before it touches the database.

    Refuses without MOONBOT_PANEL_KEY: writing a panel password in the clear into
    a file operators copy around as a backup is not a trade worth making.
    """
    if kind not in KINDS:
        raise PanelError(f"Unknown panel kind: {kind}")
    normalized = base_url.strip().rstrip("/")
    if not normalized.startswith(("http://", "https://")):
        raise PanelError("The panel address must start with http:// or https://")
    if not username.strip() or not password:
        raise PanelError("Both a panel username and password are required.")

    sealed = vault.seal(password)
    now = datetime.now(timezone.utc).isoformat()
    panel_id = f"{kind}-{secrets.token_hex(3)}"
    connection.execute(
        """INSERT INTO panels
             (id, kind, label, base_url, username, password_sealed, verify_tls,
              enabled, sort_order, created_at, updated_at)
           VALUES (?, ?, ?, ?, ?, ?, ?, 1, 100, ?, ?)""",
        (
            panel_id, kind, label or KIND_LABELS[kind], normalized,
            username.strip(), sealed, 1 if verify_tls else 0, now, now,
        ),
    )
    return panel_id


def record_result(connection: sqlite3.Connection, panel_id: str, error: str = "") -> None:
    """Stores the outcome of the last call, so the admin panel can show health."""
    now = datetime.now(timezone.utc).isoformat()
    if error:
        connection.execute(
            "UPDATE panels SET last_error=?, updated_at=? WHERE id=?",
            (error[:300], now, panel_id),
        )
    else:
        connection.execute(
            "UPDATE panels SET last_ok_at=?, last_error='', updated_at=? WHERE id=?",
            (now, now, panel_id),
        )


# ---------------------------------------------------------------- transport


def _password(panel: sqlite3.Row) -> str:
    try:
        return vault.unseal(panel["password_sealed"])
    except (vault.VaultCorrupt, vault.VaultNotConfigured) as error:
        raise PanelError(str(error)) from error


def _call(
    panel: sqlite3.Row,
    method: str,
    path: str,
    *,
    token: str = "",
    json_body: Any = None,
    form: dict[str, str] | None = None,
    cookies: Any = None,
    extra_headers: dict[str, str] | None = None,
) -> Any:
    url = f"{panel['base_url']}{path}"
    headers = {"Accept": "application/json", "User-Agent": "MoonGateBot/1.0"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    headers.update(extra_headers or {})
    try:
        response = requests.request(
            method,
            url,
            json=json_body,
            data=form,
            headers=headers,
            cookies=cookies,
            timeout=TIMEOUT,
            verify=bool(panel["verify_tls"]),
        )
    except requests.exceptions.SSLError as error:
        raise PanelError(
            "TLS verification failed. If the panel uses a self-signed certificate, "
            "turn off certificate checking for it."
        ) from error
    except requests.RequestException as error:
        raise PanelError(f"The panel is unreachable: {error}") from error

    if response.status_code in {401, 403}:
        _forget(panel["id"])
        raise PanelError("The panel rejected the stored username or password.")
    if response.status_code == 404:
        raise PanelError(f"The panel has no endpoint {path} — is the panel type correct?")
    if response.status_code >= 400:
        # The body names the offending field, which is exactly what the admin needs.
        detail = response.text[:200].replace("\n", " ")
        raise PanelError(f"Panel returned HTTP {response.status_code}: {detail}")

    if not response.content:
        return {}
    try:
        return response.json()
    except ValueError as error:
        raise PanelError(f"The panel answered {path} with something that is not JSON.") from error


def _forget(panel_id: str) -> None:
    with _lock:
        _tokens.pop(panel_id, None)


def forget_token(panel_id: str) -> None:
    """Drops a cached token — called after an admin changes a panel's password."""
    _forget(panel_id)


def _token(panel: sqlite3.Row) -> str:
    """Mints or reuses an API token for this panel."""
    panel_id = panel["id"]
    with _lock:
        cached = _tokens.get(panel_id)
        if cached and cached[1] > datetime.now(timezone.utc):
            return cached[0]

    kind = panel["kind"]
    if kind == "3x-ui":
        # 3x-ui authenticates with a session cookie, not a bearer token, so the
        # cookie jar is what gets cached under the same key.
        raise PanelError("3x-ui uses cookie login; call _xui_session instead.")

    body = _call(
        panel, "POST", "/api/admin/token",
        form={"username": panel["username"], "password": _password(panel)},
    )
    token = str((body or {}).get("access_token", ""))
    if not token:
        raise PanelError("The panel accepted the login but returned no token.")
    with _lock:
        _tokens[panel_id] = (token, datetime.now(timezone.utc) + TOKEN_TTL)
    return token


def _xui_session(panel: sqlite3.Row) -> XuiAuth:
    """Logs into old or CSRF-protected 3x-ui and returns reusable auth state."""
    try:
        return xui_login(requests, panel, _password(panel), TIMEOUT)
    except XuiAuthError as error:
        raise PanelError(str(error)) from error


# ---------------------------------------------------------------- helpers


def make_username(telegram_id: int) -> str:
    """
    A panel username that satisfies all three panels.

    Marzban enforces `[A-Za-z0-9_]{3,32}`, which is the tightest of the three, so
    it is the rule used. The random suffix keeps a buyer's second subscription from
    colliding with their first.
    """
    return f"mg_{telegram_id}_{secrets.token_hex(3)}"


def _absolute(panel: sqlite3.Row, url: str) -> str:
    """Panels return a relative subscription path; the buyer needs a full URL."""
    value = (url or "").strip()
    if not value:
        return ""
    if value.startswith(("http://", "https://")):
        return value
    origin = panel["base_url"]
    # base_url may carry a path (3x-ui web base path); the subscription path is
    # rooted at the origin, so only scheme and host are kept.
    parts = origin.split("/")
    origin = "/".join(parts[:3]) if len(parts) >= 3 else origin
    return f"{origin}/{value.lstrip('/')}"


# ---------------------------------------------------------------- Marzban


def _marzban_inbounds(panel: sqlite3.Row, token: str) -> tuple[dict[str, Any], dict[str, Any]]:
    """
    Discovers every inbound the panel offers, grouped by protocol.

    Returns (proxies, inbounds) shaped for POST /api/user. An empty result means
    the panel has no usable inbound, which is a configuration problem on the panel
    and not something to paper over with a default guess.
    """
    body = _call(panel, "GET", "/api/inbounds", token=token) or {}
    proxies: dict[str, Any] = {}
    inbounds: dict[str, Any] = {}
    for protocol, entries in body.items():
        tags = [
            str(entry.get("tag")) for entry in (entries or [])
            if isinstance(entry, dict) and entry.get("tag")
        ]
        if not tags:
            continue
        proxies[protocol] = {}
        inbounds[protocol] = tags
    if not proxies:
        raise PanelError("The Marzban panel has no inbounds to assign.")
    return proxies, inbounds


def _provision_marzban(panel: sqlite3.Row, username: str, days: int, traffic_gb: int) -> Provisioned:
    token = _token(panel)
    proxies, inbounds = _marzban_inbounds(panel, token)
    expires = datetime.now(timezone.utc) + timedelta(days=days)
    body = _call(
        panel, "POST", "/api/user", token=token,
        json_body={
            "username": username,
            "status": "active",
            # Marzban reads unix seconds. 0 would mean "never expires", which is
            # not what a 30-day subscription is.
            "expire": int(expires.timestamp()),
            "data_limit": traffic_gb * BYTES_PER_GB,
            "data_limit_reset_strategy": "no_reset",
            "proxies": proxies,
            "inbounds": inbounds,
            "note": "MoonGate Telegram store",
        },
    ) or {}

    links = [str(link) for link in (body.get("links") or []) if link]
    subscription = _absolute(panel, str(body.get("subscription_url") or ""))
    if not subscription and not links:
        raise PanelError("Marzban created the user but returned no subscription link.")
    return Provisioned(
        username=str(body.get("username") or username),
        subscription_url=subscription,
        links=links,
        expires_at=expires,
        traffic_gb=traffic_gb,
    )


# ---------------------------------------------------------------- PasarGuard


def _pasarguard_groups(panel: sqlite3.Row, token: str) -> list[int]:
    body = _call(panel, "GET", "/api/groups?limit=100", token=token) or {}
    entries = body.get("groups") if isinstance(body, dict) else body
    ids = [
        int(entry["id"]) for entry in (entries or [])
        if isinstance(entry, dict) and entry.get("id") is not None
    ]
    if not ids:
        raise PanelError("The PasarGuard panel has no groups to assign.")
    return ids


def _provision_pasarguard(panel: sqlite3.Row, username: str, days: int, traffic_gb: int) -> Provisioned:
    token = _token(panel)
    groups = _pasarguard_groups(panel, token)
    expires = datetime.now(timezone.utc) + timedelta(days=days)
    body = _call(
        panel, "POST", "/api/user", token=token,
        json_body={
            "username": username,
            "status": "active",
            # PasarGuard reads an ISO timestamp here, not an integer.
            "expire": expires.isoformat(),
            "data_limit": traffic_gb * BYTES_PER_GB,
            "data_limit_reset_strategy": "no_reset",
            "proxy_settings": {},
            "group_ids": groups,
            "note": "MoonGate Telegram store",
        },
    ) or {}

    subscription = _absolute(panel, str(body.get("subscription_url") or ""))
    if not subscription:
        raise PanelError("PasarGuard created the user but returned no subscription link.")
    links = [str(link) for link in (body.get("links") or []) if link]
    return Provisioned(
        username=str(body.get("username") or username),
        subscription_url=subscription,
        links=links,
        expires_at=expires,
        traffic_gb=traffic_gb,
    )


# ---------------------------------------------------------------- 3x-ui


def _xui(panel: sqlite3.Row, auth: XuiAuth, path: str, data: Any = None) -> Any:
    headers = {"X-CSRF-Token": auth.csrf_token} if data is not None and auth.csrf_token else None
    body = _call(panel, "POST" if data is not None else "GET", path, json_body=data,
                 cookies=auth.cookies, extra_headers=headers)
    if isinstance(body, dict) and body.get("success") is False:
        raise PanelError(str(body.get("msg") or f"3x-ui refused {path}."))
    return body.get("obj") if isinstance(body, dict) else body


def _provision_xui(panel: sqlite3.Row, username: str, days: int, traffic_gb: int) -> Provisioned:
    cookies = _xui_session(panel)
    rows = _xui(panel, cookies, "/panel/api/inbounds/list") or []
    inbound_ids = [int(row["id"]) for row in rows if row.get("enable") and row.get("id")]
    if not inbound_ids:
        raise PanelError("The 3x-ui panel has no enabled inbounds.")

    expires = datetime.now(timezone.utc) + timedelta(days=days)
    # `allLinks` is diffed rather than filtered by email: the panel returns links
    # with its own remark format, and matching on that string would break the first
    # time an admin renames an inbound.
    before = set(_xui(panel, cookies, "/panel/api/inbounds/allLinks") or [])
    _xui(panel, cookies, "/panel/api/clients/add", {
        "client": {
            "email": username,
            # One identity can span all enabled inbounds. Supplying every
            # protocol credential up front prevents 3x-ui from generating a
            # Trojan password and then replacing it while preparing SS-2022.
            "id": str(uuid.uuid4()),
            "password": base64.b64encode(secrets.token_bytes(32)).decode("ascii"),
            "auth": secrets.token_hex(16),
            "security": "auto",
            # 3x-ui names the field totalGB but stores bytes. 0 is unlimited.
            "totalGB": traffic_gb * BYTES_PER_GB,
            # Milliseconds here, unlike either of the other two panels.
            "expiryTime": int(expires.timestamp() * 1000),
            "tgId": 0,
            "limitIp": 0,
            "enable": True,
        },
        "inboundIds": inbound_ids,
    })
    after = _xui(panel, cookies, "/panel/api/inbounds/allLinks") or []
    links = [str(link) for link in after if link not in before]
    if not links:
        raise PanelError(
            "3x-ui accepted the client but produced no new link. Check that the "
            "inbounds have a host or subscription address configured."
        )
    return Provisioned(
        username=username,
        subscription_url="",
        links=links,
        expires_at=expires,
        traffic_gb=traffic_gb,
    )


# ---------------------------------------------------------------- public


PROVISIONERS = {
    "marzban": _provision_marzban,
    "pasarguard": _provision_pasarguard,
    "3x-ui": _provision_xui,
}


def provision(panel: sqlite3.Row, *, username: str, days: int, traffic_gb: int) -> Provisioned:
    """
    Creates one subscription with the product's duration and traffic volume.

    `days` must be positive; `traffic_gb` of 0 means unlimited on all three panels.
    """
    if days <= 0:
        raise PanelError("A subscription needs a duration in days.")
    provisioner = PROVISIONERS.get(panel["kind"])
    if provisioner is None:
        raise PanelError(f"Unsupported panel kind: {panel['kind']}")
    return provisioner(panel, username, days, max(0, traffic_gb))


def test_connection(panel: sqlite3.Row) -> str:
    """
    Signs in and counts what the panel offers, without creating anything.

    Returned as a one-line summary for the admin. A panel that passes this will
    provision; a panel that fails it says why before a buyer finds out.
    """
    kind = panel["kind"]
    if kind == "marzban":
        proxies, inbounds = _marzban_inbounds(panel, _token(panel))
        total = sum(len(tags) for tags in inbounds.values())
        return f"ok — {total} inbound(s) across {len(proxies)} protocol(s)"
    if kind == "pasarguard":
        groups = _pasarguard_groups(panel, _token(panel))
        return f"ok — {len(groups)} group(s)"
    cookies = _xui_session(panel)
    rows = _xui(panel, cookies, "/panel/api/inbounds/list") or []
    enabled = [row for row in rows if row.get("enable")]
    return f"ok — {len(enabled)} enabled inbound(s) of {len(rows)}"


def delivery_text(result: Provisioned) -> str:
    """
    The block handed to the buyer.

    The subscription URL is preferred and the raw links are included as a fallback:
    an app that cannot fetch a subscription can still import one link, and the
    subscription keeps working when the panel's inbounds change.
    """
    parts: list[str] = []
    if result.subscription_url:
        parts.append(result.subscription_url)
    parts.extend(result.links)
    return "\n\n".join(parts)


def describe(panel: sqlite3.Row) -> str:
    return f"{panel['label'] or KIND_LABELS.get(panel['kind'], panel['kind'])} ({panel['base_url']})"


def extra_json(value: str) -> dict[str, Any]:
    try:
        parsed = json.loads(value or "{}")
    except (ValueError, TypeError):
        return {}
    return parsed if isinstance(parsed, dict) else {}
