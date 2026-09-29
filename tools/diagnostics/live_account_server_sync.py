"""Verify account registration and server restore against a deployed backend."""

from __future__ import annotations

import argparse
import getpass
import secrets
import uuid

import requests


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-url", default="https://moongate.digshop.org")
    parser.add_argument("--admin", required=True)
    args = parser.parse_args()
    admin_password = getpass.getpass("Owner account password: ")
    session = requests.Session()
    suffix = secrets.token_hex(5)
    credentials = {
        "email": f"sync-{suffix}@example.test",
        "username": f"sync_{suffix}",
        "password": f"Temp-{secrets.token_urlsafe(18)}",
    }
    user_id = ""
    try:
        registered = session.post(
            f"{args.base_url}/v1/auth/register", json=credentials, timeout=30
        )
        registered.raise_for_status()
        account = registered.json()
        assert account.get("token"), "registration did not return a session"
        user_id = account["user_id"]
        headers = {"Authorization": f"Bearer {account['token']}"}
        server_id = str(uuid.uuid4())
        saved = session.put(
            f"{args.base_url}/v1/account/servers/{server_id}",
            headers=headers,
            json={"details": {"id": server_id, "name": "Live sync probe", "ip": "192.0.2.10"}},
            timeout=30,
        )
        saved.raise_for_status()
        snapshot = session.get(
            f"{args.base_url}/v1/account/server-sync", headers=headers, timeout=30
        )
        snapshot.raise_for_status()
        assert snapshot.json()["servers"][0]["client_id"] == server_id
        removed = session.delete(
            f"{args.base_url}/v1/account/servers/{server_id}", headers=headers, timeout=30
        )
        removed.raise_for_status()
        assert server_id in session.get(
            f"{args.base_url}/v1/account/server-sync", headers=headers, timeout=30
        ).json()["deleted_ids"]
        print("live registration and account server sync: ok")
    finally:
        if user_id:
            login = session.post(
                f"{args.base_url}/v1/auth/login",
                json={"identifier": args.admin, "password": admin_password},
                timeout=30,
            )
            login.raise_for_status()
            cleanup = session.delete(
                f"{args.base_url}/v1/admin/users/{user_id}",
                headers={"Authorization": f"Bearer {login.json()['token']}"},
                timeout=30,
            )
            cleanup.raise_for_status()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
