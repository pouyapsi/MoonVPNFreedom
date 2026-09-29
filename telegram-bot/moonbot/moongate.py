"""
MoonGate API client — the only bridge between the bot and the app's backend.

The bot buys nothing on its own behalf. Account linking uses a dedicated service
secret and two narrow integration endpoints; Plus delivery can separately sign
in with a MoonGate administrator account when that optional product is enabled:

  * link Telegram with a one-time code → POST /v1/integrations/telegram/link
  * read the linked canonical account  → GET  /v1/integrations/telegram/users/<id>
  * find an account by email           → GET  /v1/admin/users?search=<email>
  * extend that account's Plus         → POST /v1/admin/users/<id> {grant_plus_days}

The bot never reads a customer's password, never creates an account and never
touches saved server credentials. The service secret cannot grant Plus or access
the administrator API.

The session token is held in module scope for its lifetime and is never written to
the database or a log, matching how the website holds it.
"""
from __future__ import annotations

import logging
import threading
from datetime import datetime, timedelta, timezone
from typing import Any

import requests

from . import config

log = logging.getLogger("moonbot.moongate")

# A backend session is valid for 30 days; refreshing a day early avoids racing the
# expiry in the middle of a delivery.
SESSION_LIFETIME = timedelta(days=29)

_lock = threading.Lock()
_token: str = ""
_token_at: datetime | None = None


class MoonGateUnavailable(RuntimeError):
    """The API could not be reached or answered unexpectedly."""


class MoonGateNotConfigured(RuntimeError):
    """No administrator credentials for the MoonGate API on this server."""


class AccountNotFound(RuntimeError):
    """No MoonGate account holds that email address."""


class InvalidLinkCode(RuntimeError):
    """The one-time account link code is invalid or expired."""


def configured() -> bool:
    email, password = config.moongate_credentials()
    return bool(email and password)


def _request(method: str, path: str, *, token: str = "", json_body: Any = None, params: Any = None) -> Any:
    url = f"{config.moongate_api()}{path}"
    headers = {"Accept": "application/json", "User-Agent": "MoonGateBot/1.0"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    try:
        response = requests.request(
            method, url, json=json_body, params=params, headers=headers, timeout=20
        )
    except requests.RequestException as error:
        raise MoonGateUnavailable(str(error)) from error

    if response.status_code == 404:
        raise AccountNotFound(path)
    if response.status_code in {401, 403}:
        # The stored session is stale or the role was revoked. Clearing it makes the
        # next call sign in again rather than failing forever.
        _forget()
        raise MoonGateUnavailable(f"{path}: not authorised ({response.status_code})")
    if response.status_code >= 400:
        raise MoonGateUnavailable(f"{path}: HTTP {response.status_code}")

    if not response.content:
        return None
    try:
        return response.json()
    except ValueError as error:
        raise MoonGateUnavailable(f"{path}: non-JSON reply") from error


def _forget() -> None:
    global _token, _token_at
    with _lock:
        _token, _token_at = "", None


def _session() -> str:
    """Returns a valid admin token, signing in if needed."""
    global _token, _token_at
    with _lock:
        if _token and _token_at and _token_at + SESSION_LIFETIME > datetime.now(timezone.utc):
            return _token

    email, password = config.moongate_credentials()
    if not (email and password):
        raise MoonGateNotConfigured("MOONBOT_MOONGATE_EMAIL / _PASSWORD are not set.")

    body = _request("POST", "/v1/auth/login", json_body={"identifier": email, "password": password})
    token = str((body or {}).get("token", ""))
    if not token:
        raise MoonGateUnavailable("Login returned no token.")
    if str((body or {}).get("role", "")) != "admin":
        # Failing loudly here is the point: a non-admin token would produce 403s at
        # delivery time, long after the buyer paid.
        raise MoonGateUnavailable("The configured MoonGate account is not an administrator.")

    with _lock:
        _token, _token_at = token, datetime.now(timezone.utc)
    return token


def find_account(email: str) -> dict[str, Any]:
    """
    Looks an account up by exact email.

    The admin search is a LIKE match, so the result is filtered here: a buyer who
    types `ali@x.com` must not have Plus granted to `ali@x.com.tr`.
    """
    wanted = email.strip().lower()
    if not wanted:
        raise AccountNotFound("")
    rows = _request(
        "GET", "/v1/admin/users", token=_session(), params={"search": wanted, "limit": 50}
    ) or []
    for row in rows:
        if str(row.get("email", "")).strip().lower() == wanted:
            return row
    raise AccountNotFound(wanted)


def grant_plus(email: str, days: int) -> dict[str, Any]:
    """
    Extends Plus on the account holding `email` and returns the updated row.

    Extends rather than replaces: the backend's grant_plus() starts from the later
    of now and the current expiry, so buying a second month while the first is
    still running adds to it instead of throwing the remainder away.
    """
    account = find_account(email)
    updated = _request(
        "POST",
        f"/v1/admin/users/{account['id']}",
        token=_session(),
        json_body={"grant_plus_days": max(1, int(days)), "verified": True},
    )
    return updated or account


def health() -> bool:
    try:
        body = _request("GET", "/health")
    except (MoonGateUnavailable, AccountNotFound):
        return False
    return bool(body)


def _service_request(method: str, path: str, *, json_body: Any = None) -> Any:
    key = config.moongate_service_key()
    if not key:
        raise MoonGateNotConfigured("MOONBOT_MOONGATE_SERVICE_KEY is not set.")
    url = f"{config.moongate_api()}{path}"
    try:
        response = requests.request(
            method,
            url,
            json=json_body,
            headers={
                "Accept": "application/json",
                "User-Agent": "MoonGateBot/1.0",
                "X-MoonGate-Bot-Key": key,
            },
            timeout=20,
        )
    except requests.RequestException as error:
        raise MoonGateUnavailable(str(error)) from error
    if response.status_code == 404:
        raise InvalidLinkCode(path)
    if response.status_code >= 400:
        raise MoonGateUnavailable(f"{path}: HTTP {response.status_code}")
    return response.json() if response.content else None


def link_telegram(code: str, telegram_id: int, username: str, first_name: str) -> dict[str, Any]:
    return _service_request(
        "POST",
        "/v1/integrations/telegram/link",
        json_body={
            "code": code.strip().upper(),
            "telegram_id": telegram_id,
            "username": username,
            "first_name": first_name,
        },
    ) or {}


def linked_telegram_user(telegram_id: int) -> dict[str, Any] | None:
    try:
        return _service_request("GET", f"/v1/integrations/telegram/users/{telegram_id}")
    except InvalidLinkCode:
        return None
