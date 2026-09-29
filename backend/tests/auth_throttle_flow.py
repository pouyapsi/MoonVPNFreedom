"""HTTP checks for the account-level signup and password limits."""

import base64
import os
import tempfile
from pathlib import Path

from fastapi.testclient import TestClient

os.environ["MOONVPN_MASTER_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_TOKEN_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_DEVICE_HASH_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONGATE_DB_PATH"] = str(Path(tempfile.mkdtemp()) / "auth.db")
os.environ["MOONGATE_REQUIRE_EMAIL_VERIFICATION"] = "false"

from moonvpn_backend.main import app, initialize_database  # noqa: E402


def main() -> int:
    initialize_database()
    client = TestClient(app)
    account = {
        "email": "limited@example.test",
        "username": "limited_user",
        "password": "TemporaryTestPassword1",
    }
    assert client.post("/v1/auth/register", json=account).status_code == 200
    for _ in range(5):
        response = client.post("/v1/auth/login", json={
            "identifier": account["username"], "password": "IncorrectPassword1"
        })
        assert response.status_code == 401, response.text
    blocked = client.post("/v1/auth/login", json={
        "identifier": account["username"], "password": account["password"]
    })
    assert blocked.status_code == 429 and int(blocked.headers["Retry-After"]) > 0
    for _ in range(2):
        assert client.post("/v1/auth/register", json=account).status_code == 409
    blocked_signup = client.post("/v1/auth/register", json=account)
    assert blocked_signup.status_code == 429
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
