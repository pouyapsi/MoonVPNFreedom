"""End-to-end coverage for administrator-assisted password recovery."""
from __future__ import annotations

import base64
import os
import tempfile
from pathlib import Path

WORKDIR = Path(tempfile.mkdtemp(prefix="moongate-password-recovery-"))
os.environ["MOONVPN_MASTER_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_TOKEN_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_DEVICE_HASH_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONGATE_DB_PATH"] = str(WORKDIR / "test.db")
os.environ["MOONGATE_RELEASE_DIR"] = str(WORKDIR / "releases")
os.environ["MOONGATE_REQUIRE_EMAIL_VERIFICATION"] = "false"

from fastapi.testclient import TestClient  # noqa: E402

from moonvpn_backend.main import app, db, hash_password, initialize_database, utc_now  # noqa: E402


def main() -> int:
    initialize_database()
    owner_password = "OwnerTestPassword1"
    original_password = "CustomerPassword1"
    with db() as connection:
        now = utc_now().isoformat()
        connection.execute(
            """INSERT INTO users
               (id, email, username, password_hash, created_at, role, email_verified_at)
               VALUES ('owner-id', 'owner@example.test', 'owner', ?, ?, 'admin', ?)""",
            (hash_password(owner_password), now, now),
        )

    client = TestClient(app)
    customer = client.post("/v1/auth/register", json={
        "email": "customer@example.test",
        "username": "customer",
        "password": original_password,
    }).json()
    old_token = customer["token"]
    admin = client.post("/v1/auth/login", json={
        "identifier": "owner",
        "password": owner_password,
    }).json()
    admin_headers = {"Authorization": f"Bearer {admin['token']}"}

    reset = client.post(
        f"/v1/admin/users/{customer['user_id']}/temporary-password",
        headers=admin_headers,
    )
    assert reset.status_code == 200, reset.text
    temporary_password = reset.json()["temporary_password"]
    assert len(temporary_password) >= 18

    assert client.get(
        "/v1/store/orders/mine", headers={"Authorization": f"Bearer {old_token}"}
    ).status_code == 401
    assert client.post("/v1/auth/login", json={
        "identifier": "customer",
        "password": original_password,
    }).status_code == 401

    temporary_login = client.post("/v1/auth/login", json={
        "identifier": "customer",
        "password": temporary_password,
    })
    assert temporary_login.status_code == 200, temporary_login.text
    assert temporary_login.json()["must_change_password"] is True

    changed = client.post(
        "/v1/account/change-password",
        headers={"Authorization": f"Bearer {temporary_login.json()['token']}"},
        json={
            "current_password": temporary_password,
            "new_password": "CustomerNewPassword2",
        },
    )
    assert changed.status_code == 200, changed.text
    assert changed.json()["must_change_password"] is False
    assert client.post("/v1/auth/login", json={
        "identifier": "customer",
        "password": temporary_password,
    }).status_code == 401
    assert client.post("/v1/auth/login", json={
        "identifier": "customer",
        "password": "CustomerNewPassword2",
    }).status_code == 200

    print("password recovery: ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
