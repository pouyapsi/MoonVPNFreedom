"""Publish an APK after transferring it to the release host over pinned SSH."""
from __future__ import annotations

import argparse
import base64
import getpass
import hashlib
import json
from pathlib import Path
import secrets

import paramiko
import requests


HOST = "89.251.8.204"
HOST_KEY = "AAAAC3NzaC1lZDI1NTE5AAAAILDT2VixEKGep58YA/SZF58+78Hl3nUGJ3ylldobgNr/"


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("apk", type=Path)
    parser.add_argument("--base-url", default="https://moongate.digshop.org")
    parser.add_argument("--username", required=True)
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--version-code", type=int, required=True)
    parser.add_argument("--notes-fa", default="")
    parser.add_argument("--notes-en", default="")
    args = parser.parse_args()

    owner_password = getpass.getpass("Owner account password: ")
    ssh_password = getpass.getpass("Release host SSH password: ")
    expected_hash = hashlib.sha256(args.apk.read_bytes()).hexdigest()
    session = requests.Session()
    login = session.post(f"{args.base_url}/v1/auth/login",
                         json={"identifier": args.username, "password": owner_password}, timeout=30)
    login.raise_for_status()
    token = login.json()["token"]

    transport = paramiko.Transport((HOST, 22))
    transport.start_client(timeout=20)
    if transport.get_remote_server_key().get_base64() != HOST_KEY:
        transport.close()
        raise RuntimeError("Release host key does not match the pinned key")
    transport.auth_password("root", ssh_password)
    remote_apk = "/var/tmp/moongate-release-" + secrets.token_hex(8) + ".apk"
    sftp = paramiko.SFTPClient.from_transport(transport)
    try:
        sftp.put(str(args.apk.resolve()), remote_apk)
        sftp.chmod(remote_apk, 0o600)
    finally:
        sftp.close()

    payload = {
        "token": token,
        "file": remote_apk,
        "filename": args.apk.name,
        "version_name": args.version_name,
        "version_code": args.version_code,
        "notes_fa": args.notes_fa,
        "notes_en": args.notes_en,
    }
    encoded = base64.b64encode(json.dumps(payload).encode()).decode()
    remote = r'''
import base64, json, os, requests, sys
p = json.loads(base64.b64decode(sys.stdin.read()).decode())
try:
    with open(p["file"], "rb") as source:
        response = requests.post(
            "http://127.0.0.1:9080/v1/admin/releases",
            headers={"Authorization": "Bearer " + p["token"]},
            data={"version_name": p["version_name"], "version_code": str(p["version_code"]),
                  "release_notes_fa": p["notes_fa"], "release_notes_en": p["notes_en"]},
            files={"file": (p["filename"], source, "application/vnd.android.package-archive")},
            timeout=600,
        )
    response.raise_for_status()
    print(json.dumps(response.json(), separators=(",", ":")))
finally:
    try: os.unlink(p["file"])
    except FileNotFoundError: pass
'''
    channel = transport.open_session()
    remote_code = base64.b64encode(remote.encode()).decode()
    channel.exec_command(
        "/opt/moongate-backend/venv/bin/python -c "
        + repr("import base64;exec(base64.b64decode(" + repr(remote_code) + "))")
    )
    channel.sendall(encoded.encode())
    channel.shutdown_write()
    stdout = channel.makefile("r").read().decode()
    stderr = channel.makefile_stderr("r").read().decode()
    status = channel.recv_exit_status()
    transport.close()
    if status != 0:
        raise RuntimeError(stderr.strip() or "Server-side release registration failed")
    release = json.loads(stdout.strip().splitlines()[-1])
    assert release["sha256"].lower() == expected_hash
    assert int(release["size_bytes"]) == args.apk.stat().st_size

    current = session.get(f"{args.base_url}/v1/releases/current", timeout=30)
    current.raise_for_status()
    current_release = current.json()
    assert current_release["download_url"] == release["download_url"]
    assert current_release["sha256"].lower() == expected_hash
    download_url = f"{args.base_url}{release['download_url']}"
    probe = session.get(download_url, headers={"Range": "bytes=0-3"}, stream=True, timeout=30)
    probe.raise_for_status()
    assert next(probe.iter_content(4)).startswith(b"PK")
    probe.close()
    print(f"published: {download_url}")
    print(f"sha256: {expected_hash.upper()}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
