"""Authenticated deletion requests and owner-only queue access."""

import base64
import os
import tempfile
from pathlib import Path

from fastapi.testclient import TestClient

os.environ["MOONVPN_MASTER_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_TOKEN_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_DEVICE_HASH_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONGATE_DB_PATH"] = str(Path(tempfile.mkdtemp()) / "deletion.db")
os.environ["MOONGATE_REQUIRE_EMAIL_VERIFICATION"] = "false"

from moonvpn_backend.main import app, db, initialize_database  # noqa: E402


def register(client: TestClient, username: str) -> dict:
    response = client.post("/v1/auth/register", json={
        "email": f"{username}@example.test", "username": username,
        "password": "TemporaryTestPassword1",
    })
    assert response.status_code == 200, response.text
    return response.json()


def main() -> int:
    initialize_database()
    client = TestClient(app)
    user = register(client, "deletion_user")
    owner = register(client, "deletion_owner")
    with db() as connection:
        connection.execute("UPDATE users SET role='admin' WHERE id=?", (owner["user_id"],))
    user_headers = {"Authorization": f"Bearer {user['token']}"}
    owner_headers = {"Authorization": f"Bearer {owner['token']}"}
    assert client.get("/v1/account/deletion-request", headers=user_headers).json() is None
    assert client.post("/v1/account/deletion-request").status_code == 401
    first = client.post("/v1/account/deletion-request", headers=user_headers)
    second = client.post("/v1/account/deletion-request", headers=user_headers)
    assert first.status_code == 200 and first.json() == second.json()
    assert first.json()["status"] == "requested"
    assert client.get("/v1/account/deletion-request", headers=user_headers).json() == first.json()
    assert client.get("/v1/admin/account-deletion-requests", headers=user_headers).status_code == 403
    assert client.post("/v1/account/deletion-request", headers=owner_headers).status_code == 409
    queue = client.get("/v1/admin/account-deletion-requests", headers=owner_headers)
    assert queue.status_code == 200 and queue.json()[0]["user_id"] == user["user_id"]
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
