"""3x-ui cookie authentication, including the v3 CSRF handshake."""
from __future__ import annotations

from typing import Any, NamedTuple


class XuiAuth(NamedTuple):
    cookies: Any
    csrf_token: str


class XuiAuthError(RuntimeError):
    pass


def login(requests_module: Any, panel: Any, password: str, timeout: int) -> XuiAuth:
    base = panel["base_url"]
    verify = bool(panel["verify_tls"])
    headers = {"Accept": "application/json", "User-Agent": "MoonGateBot/1.0"}
    cookies: Any = {}
    csrf = ""
    try:
        handshake = requests_module.get(
            f"{base}/csrf-token", headers=headers, timeout=timeout, verify=verify
        )
        if handshake.status_code != 404:
            if handshake.status_code >= 400:
                raise XuiAuthError(f"3x-ui CSRF handshake returned HTTP {handshake.status_code}.")
            body = handshake.json()
            csrf = str((body or {}).get("obj") or (body or {}).get("token") or "")
            if not csrf:
                raise XuiAuthError("3x-ui returned no CSRF token.")
            cookies = handshake.cookies
    except requests_module.exceptions.SSLError as error:
        raise XuiAuthError("TLS verification failed for the 3x-ui panel.") from error
    except requests_module.RequestException as error:
        raise XuiAuthError(f"The 3x-ui panel is unreachable: {error}") from error
    except ValueError as error:
        raise XuiAuthError("3x-ui returned an invalid CSRF response.") from error

    if csrf:
        headers["X-CSRF-Token"] = csrf
    try:
        response = requests_module.post(
            f"{base}/login",
            data={"username": panel["username"], "password": password},
            cookies=cookies,
            timeout=timeout,
            verify=verify,
            headers=headers,
        )
    except requests_module.exceptions.SSLError as error:
        raise XuiAuthError("TLS verification failed for the 3x-ui panel.") from error
    except requests_module.RequestException as error:
        raise XuiAuthError(f"The 3x-ui panel is unreachable: {error}") from error
    if response.status_code >= 400:
        raise XuiAuthError(f"3x-ui login returned HTTP {response.status_code}.")
    try:
        body = response.json()
    except ValueError as error:
        raise XuiAuthError("3x-ui login did not return JSON; check the web base path.") from error
    if not body.get("success"):
        raise XuiAuthError(str(body.get("msg") or "3x-ui rejected the username or password."))
    if hasattr(cookies, "update"):
        cookies.update(response.cookies)
    elif response.cookies:
        cookies = response.cookies
    if not cookies:
        raise XuiAuthError("3x-ui accepted the login but set no session cookie.")
    return XuiAuth(cookies, csrf)
