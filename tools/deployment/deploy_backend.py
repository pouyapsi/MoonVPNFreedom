"""Securely deploy MoonGate backend, site build and owner configuration."""
from __future__ import annotations

import argparse
import getpass
import secrets
import shlex
from datetime import datetime, timezone
from pathlib import Path

import requests

try:
    from .program_bot_connection import connect, run
except ImportError:
    from program_bot_connection import connect, run

ROOT = Path(__file__).resolve().parents[2]


def mkdir(sftp, path: str) -> None:
    current = ""
    for part in path.strip("/").split("/"):
        current += "/" + part
        try:
            sftp.mkdir(current, mode=0o700)
        except OSError:
            pass


def upload_tree(sftp, source: Path, destination: str) -> None:
    mkdir(sftp, destination)
    for item in source.rglob("*"):
        if item.is_dir() or "__pycache__" in item.parts or item.suffix in {".pyc", ".pyo"}:
            continue
        relative = item.relative_to(source).as_posix()
        remote = f"{destination}/{relative}"
        mkdir(sftp, remote.rsplit("/", 1)[0])
        sftp.put(str(item), remote)


def verify_live(base_url: str, owner_email: str, owner_username: str, owner_password: str) -> None:
    session = requests.Session()
    session.headers["User-Agent"] = "MoonGate-deployment-verifier/1"
    health = session.get(f"{base_url}/health", timeout=25)
    health.raise_for_status()
    assert health.json().get("status") == "ok"

    owner = session.post(
        f"{base_url}/v1/auth/login",
        json={"identifier": owner_username, "password": owner_password},
        timeout=25,
    )
    owner.raise_for_status()
    owner_body = owner.json()
    assert owner_body["email"] == owner_email
    assert owner_body["username"] == owner_username
    assert owner_body["role"] == "admin"
    assert owner_body["plan"] == "plus" and owner_body["permanent"] is True

    marker = secrets.token_hex(6)
    test_password = secrets.token_urlsafe(18)
    registration = session.post(
        f"{base_url}/v1/auth/register",
        json={
            "email": f"deployment-{marker}@example.test",
            "username": f"deploy_{marker}",
            "password": test_password,
        },
        timeout=25,
    )
    registration.raise_for_status()
    test_body = registration.json()
    assert test_body.get("token") and test_body.get("plan") == "free"

    login = session.post(
        f"{base_url}/v1/auth/login",
        json={"identifier": f"deploy_{marker}", "password": test_password},
        timeout=25,
    )
    login.raise_for_status()
    assert login.json().get("user_id") == test_body.get("user_id")

    removed = session.delete(
        f"{base_url}/v1/admin/users/{test_body['user_id']}",
        headers={"Authorization": f"Bearer {owner_body['token']}"},
        timeout=25,
    )
    assert removed.status_code == 204, removed.text
    print("public health: ok")
    print("owner username/password and permanent Plus role: ok")
    print("temporary no-email registration and login: ok (test account removed)")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("host")
    parser.add_argument("--domain", default="moongate.digshop.org")
    parser.add_argument("--owner-email", required=True)
    parser.add_argument("--owner-username", required=True)
    args = parser.parse_args()
    owner_email = args.owner_email.strip().lower()
    owner_username = args.owner_username.strip().lower()
    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S")
    remote_stage = f"/root/.moongate-deploy-{stamp}"

    client = connect(args.host)
    try:
        owner_password = getpass.getpass("Owner account password: ")
        run(client, f"install -d -m 0700 {shlex.quote(remote_stage)}")
        sftp = client.open_sftp()
        try:
            mkdir(sftp, f"{remote_stage}/deploy")
            upload_tree(sftp, ROOT / "backend" / "moonvpn_backend", f"{remote_stage}/backend/moonvpn_backend")
            sftp.put(str(ROOT / "backend" / "requirements.txt"), f"{remote_stage}/backend/requirements.txt")
            for name in ("nginx-moongate.conf", "moongate-backend-release.service"):
                sftp.put(str(ROOT / "backend" / "deploy" / name), f"{remote_stage}/deploy/{name}")
            for name in ("install_backend_remote.sh", "configure_backend_env.py"):
                sftp.put(str(ROOT / "tools" / "deployment" / name), f"{remote_stage}/deploy/{name}")
            upload_tree(sftp, ROOT / "website" / "dist", f"{remote_stage}/website-dist")
        finally:
            sftp.close()

        installer = f"{remote_stage}/deploy/install_backend_remote.sh"
        run(
            client,
            "bash {} {} {} {} {}".format(
                shlex.quote(installer),
                shlex.quote(remote_stage),
                shlex.quote(args.domain),
                shlex.quote(owner_email),
                shlex.quote(stamp),
            ),
        )
        configure = f"{remote_stage}/deploy/configure_backend_env.py"
        run(
            client,
            "python3 {} {} {} {}".format(
                shlex.quote(configure),
                shlex.quote("/etc/moongate-backend/backend.env"),
                shlex.quote(owner_email),
                shlex.quote(owner_username),
            ),
            payload=owner_password + "\n",
        )
        run(
            client,
            "set -eu; systemctl enable --now moongate-backend >/dev/null; "
            "systemctl restart moongate-backend; "
            "for i in $(seq 1 30); do curl -fsS http://127.0.0.1:9080/health && break; sleep 1; done; "
            "curl -fsS http://127.0.0.1:9080/health >/dev/null; "
            "nginx -t; systemctl reload nginx; "
            f"rm -rf -- {shlex.quote(remote_stage)}",
        )
    finally:
        client.close()

    verify_live(f"https://{args.domain}", owner_email, owner_username, owner_password)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
