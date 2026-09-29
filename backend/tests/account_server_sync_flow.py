"""Account-owned encrypted server storage, restore and deletion tombstones."""

import base64
import os
import tempfile
from pathlib import Path

from fastapi.testclient import TestClient

os.environ["MOONVPN_MASTER_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_TOKEN_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_DEVICE_HASH_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONGATE_DB_PATH"] = str(Path(tempfile.mkdtemp()) / "server-sync.db")
os.environ["MOONGATE_REQUIRE_EMAIL_VERIFICATION"] = "false"

from moonvpn_backend.main import app, db, initialize_database  # noqa: E402


def register(client: TestClient) -> dict:
    response = client.post("/v1/auth/register", json={
        "email": "sync@example.test",
        "username": "sync_user",
        "password": "TemporaryTestPassword1",
    })
    assert response.status_code == 200, response.text
    return response.json()


def main() -> int:
    initialize_database()
    client = TestClient(app)
    account = register(client)
    headers = {"Authorization": f"Bearer {account['token']}"}
    server_id = "11111111-2222-3333-4444-555555555555"
    details = {"id": "wrong", "name": "Main", "ip": "203.0.113.10", "sshPassword": "secret"}

    stored = client.put(f"/v1/account/servers/{server_id}", headers=headers, json={"details": details})
    assert stored.status_code == 200, stored.text
    assert stored.json()["details"]["id"] == server_id

    snapshot = client.get("/v1/account/server-sync", headers=headers)
    assert snapshot.status_code == 200, snapshot.text
    assert snapshot.json()["servers"][0]["details"]["sshPassword"] == "secret"

    with db() as connection:
        row = connection.execute(
            "SELECT encrypted_details FROM account_servers WHERE user_id=? AND client_id=?",
            (account["user_id"], server_id),
        ).fetchone()
        assert row and "secret" not in row["encrypted_details"]

    removed = client.delete(f"/v1/account/servers/{server_id}", headers=headers)
    assert removed.status_code == 204, removed.text
    after_delete = client.get("/v1/account/server-sync", headers=headers).json()
    assert after_delete["servers"] == []
    assert after_delete["deleted_ids"] == [server_id]

    stale_restore = client.put(
        f"/v1/account/servers/{server_id}", headers=headers, json={"details": details}
    )
    assert stale_restore.status_code == 409

    login = client.post("/v1/auth/login", json={
        "identifier": "sync_user", "password": "TemporaryTestPassword1"
    })
    assert login.status_code == 200, login.text
    restored_headers = {"Authorization": f"Bearer {login.json()['token']}"}
    assert client.get("/v1/account/server-sync", headers=restored_headers).json()["deleted_ids"] == [server_id]
    print("account server sync: ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
