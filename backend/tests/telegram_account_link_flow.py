"""Securely link one Telegram identity to the canonical MoonGate account."""
from __future__ import annotations

import base64
import os
import tempfile
from pathlib import Path


WORKDIR = Path(tempfile.mkdtemp(prefix="moongate-telegram-link-"))
os.environ["MOONVPN_MASTER_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_TOKEN_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_DEVICE_HASH_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONGATE_DB_PATH"] = str(WORKDIR / "accounts.db")
os.environ["MOONGATE_TELEGRAM_BOT_SERVICE_KEY"] = "test-service-key"

from fastapi.testclient import TestClient  # noqa: E402
from moonvpn_backend.main import app, db, hash_password, initialize_database, utc_now  # noqa: E402


def main() -> int:
    initialize_database()
    now = utc_now().isoformat()
    with db() as connection:
        connection.execute(
            """INSERT INTO users
               (id, email, username, password_hash, created_at, role, email_verified_at)
               VALUES ('linked-user', 'linked@example.test', 'linked-user', ?, ?, 'user', ?)""",
            (hash_password("LinkedAccountPassword1"), now, now),
        )

    client = TestClient(app)
    login = client.post(
        "/v1/auth/login",
        json={"identifier": "linked@example.test", "password": "LinkedAccountPassword1"},
    )
    assert login.status_code == 200, login.text
    account_headers = {"Authorization": f"Bearer {login.json()['token']}"}
    service_headers = {"X-MoonGate-Bot-Key": "test-service-key"}

    status = client.get("/v1/account/telegram-link", headers=account_headers)
    assert status.status_code == 200 and not status.json()["linked"]
    issued = client.post("/v1/account/telegram-link/code", headers=account_headers)
    assert issued.status_code == 200, issued.text
    code = issued.json()["code"]

    denied = client.post(
        "/v1/integrations/telegram/link",
        json={"code": code, "telegram_id": 12345},
    )
    assert denied.status_code == 401
    linked = client.post(
        "/v1/integrations/telegram/link",
        headers=service_headers,
        json={"code": code, "telegram_id": 12345, "username": "telegram-user", "first_name": "Test"},
    )
    assert linked.status_code == 200, linked.text
    assert linked.json()["email"] == "linked@example.test"
    assert client.post(
        "/v1/integrations/telegram/link",
        headers=service_headers,
        json={"code": code, "telegram_id": 12345},
    ).status_code == 404

    fetched = client.get("/v1/integrations/telegram/users/12345", headers=service_headers)
    assert fetched.status_code == 200 and fetched.json()["user_id"] == "linked-user"
    status = client.get("/v1/account/telegram-link", headers=account_headers)
    assert status.json()["linked"] and status.json()["telegram_id"] == 12345
    assert client.delete("/v1/account/telegram-link", headers=account_headers).status_code == 204
    assert client.get("/v1/integrations/telegram/users/12345", headers=service_headers).status_code == 404
    print("telegram account link flow: ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
