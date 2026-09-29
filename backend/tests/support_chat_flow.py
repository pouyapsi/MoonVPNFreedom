"""Conversation isolation, owner inbox and send limit checks."""

import base64
import os
import tempfile
from pathlib import Path

from fastapi.testclient import TestClient

os.environ["MOONVPN_MASTER_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_TOKEN_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_DEVICE_HASH_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONGATE_DB_PATH"] = str(Path(tempfile.mkdtemp()) / "support.db")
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
    user = register(client, "support_user")
    owner = register(client, "support_owner")
    other = register(client, "support_other")
    with db() as connection:
        connection.execute("UPDATE users SET role='admin' WHERE id=?", (owner["user_id"],))
    user_headers = {"Authorization": f"Bearer {user['token']}"}
    owner_headers = {"Authorization": f"Bearer {owner['token']}"}
    other_headers = {"Authorization": f"Bearer {other['token']}"}

    assert client.get("/v1/admin/support/threads", headers=user_headers).status_code == 403
    sent = client.post("/v1/support/messages", headers=user_headers, json={"text": "Need help"})
    assert sent.status_code == 200, sent.text
    assert client.get("/v1/support/messages", headers=other_headers).json() == []
    inbox = client.get("/v1/admin/support/threads", headers=owner_headers)
    assert inbox.status_code == 200 and inbox.json()[0]["user_id"] == user["user_id"]
    reply = client.post(f"/v1/admin/support/threads/{user['user_id']}",
        headers=owner_headers, json={"text": "We can help"})
    assert reply.status_code == 200
    thread = client.get("/v1/support/messages", headers=user_headers).json()
    assert [item["sender"] for item in thread] == ["user", "owner"]
    for _ in range(9):
        assert client.post("/v1/support/messages", headers=user_headers,
            json={"text": "Follow-up"}).status_code == 200
    assert client.post("/v1/support/messages", headers=user_headers,
        json={"text": "Too many"}).status_code == 429
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
