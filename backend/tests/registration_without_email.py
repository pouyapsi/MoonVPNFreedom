"""Focused smoke test for temporary registration without outbound email."""
from __future__ import annotations

import base64
import os
import tempfile
from pathlib import Path

WORKDIR = Path(tempfile.mkdtemp(prefix="moongate-no-email-"))
os.environ["MOONVPN_MASTER_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_TOKEN_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_DEVICE_HASH_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONGATE_DB_PATH"] = str(WORKDIR / "test.db")
os.environ["MOONGATE_RELEASE_DIR"] = str(WORKDIR / "releases")
os.environ["MOONVPN_PERMANENT_PLUS_EMAILS"] = "owner@example.test"
os.environ["MOONGATE_REQUIRE_EMAIL_VERIFICATION"] = "false"

from fastapi.testclient import TestClient  # noqa: E402

from moonvpn_backend import mailer  # noqa: E402
from moonvpn_backend.main import app, db, initialize_database  # noqa: E402


def main() -> int:
    initialize_database()
    mailer.send_verification_code = lambda *_: (_ for _ in ()).throw(  # type: ignore[assignment]
        AssertionError("email must not be sent")
    )
    client = TestClient(app)
    credentials = {
        "email": "new-user@example.test",
        "username": "new_user",
        "password": "TemporaryTestPassword1",
    }

    registered = client.post("/v1/auth/register", json=credentials)
    assert registered.status_code == 200, registered.text
    body = registered.json()
    assert body["token"] and body["plan"] == "free" and body["role"] == "user"

    login = client.post(
        "/v1/auth/login",
        json={"identifier": credentials["username"], "password": credentials["password"]},
    )
    assert login.status_code == 200, login.text
    assert login.json()["user_id"] == body["user_id"]

    with db() as connection:
        row = connection.execute(
            "SELECT email_verified_at FROM users WHERE id=?", (body["user_id"],)
        ).fetchone()
        assert row and row["email_verified_at"]

    print("registration without email: ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
