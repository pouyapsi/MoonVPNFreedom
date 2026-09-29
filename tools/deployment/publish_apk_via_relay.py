"""Publish an APK through a pinned relay, then verify it on the main site."""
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


RELAY_HOST = "188.121.107.168"
RELAY_HOST_KEY = "AAAAC3NzaC1lZDI1NTE5AAAAIHHApHeeah7mR3HFYzHUWNeZRa7lCOkNLhWT1fOgr2L1"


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

    apk = args.apk.resolve()
    if not apk.is_file():
        raise FileNotFoundError(apk)
    owner_password = getpass.getpass("Owner account password: ")
    relay_password = getpass.getpass("Relay SSH password: ")
    expected_hash = hashlib.sha256(apk.read_bytes()).hexdigest()

    session = requests.Session()
    login = session.post(
        f"{args.base_url}/v1/auth/login",
        json={"identifier": args.username, "password": owner_password},
        timeout=30,
    )
    login.raise_for_status()
    token = login.json()["token"]

    transport = paramiko.Transport((RELAY_HOST, 22))
    transport.start_client(timeout=20)
    if transport.get_remote_server_key().get_base64() != RELAY_HOST_KEY:
        transport.close()
        raise RuntimeError("Relay host key does not match the pinned key")
    transport.auth_password("root", relay_password)
    remote_apk = "/var/tmp/moongate-relay-release-" + secrets.token_hex(8) + ".apk"
    sftp = paramiko.SFTPClient.from_transport(transport)
    try:
        sftp.put(str(apk), remote_apk)
        sftp.chmod(remote_apk, 0o600)
    finally:
        sftp.close()

    payload = {
        "base_url": args.base_url,
        "token": token,
        "file": remote_apk,
        "filename": apk.name,
        "version_name": args.version_name,
        "version_code": args.version_code,
        "notes_fa": args.notes_fa,
        "notes_en": args.notes_en,
    }
    encoded = base64.b64encode(json.dumps(payload).encode()).decode()
    remote = r'''
import base64, json, os, pathlib, subprocess, sys, tempfile

p = json.loads(base64.b64decode(sys.stdin.read()).decode())

def quoted(value):
    return str(value).replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n")

config_path = None
try:
    fd, config_path = tempfile.mkstemp(prefix="moongate-release-", suffix=".curl")
    os.fchmod(fd, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as config:
        config.write('url = "' + quoted(p["base_url"] + "/v1/admin/releases") + '"\n')
        config.write('header = "Authorization: Bearer ' + quoted(p["token"]) + '"\n')
        config.write('form = "version_name=' + quoted(p["version_name"]) + '"\n')
        config.write('form = "version_code=' + quoted(p["version_code"]) + '"\n')
        config.write('form = "release_notes_fa=' + quoted(p["notes_fa"]) + '"\n')
        config.write('form = "release_notes_en=' + quoted(p["notes_en"]) + '"\n')
        config.write('form = "file=@' + quoted(p["file"]) + ';filename=' +
                     quoted(p["filename"]) +
                     ';type=application/vnd.android.package-archive"\n')
    completed = subprocess.run(
        ["curl", "--silent", "--show-error", "--fail-with-body", "--config", config_path],
        capture_output=True,
        timeout=900,
    )
    if completed.returncode != 0:
        detail = (completed.stderr + completed.stdout).decode("utf-8", "replace").strip()
        raise RuntimeError(detail or "Relay release request failed")
    print(completed.stdout.decode("utf-8"))
finally:
    if config_path:
        try: os.unlink(config_path)
        except FileNotFoundError: pass
    try: os.unlink(p["file"])
    except FileNotFoundError: pass
'''
    channel = transport.open_session()
    remote_code = base64.b64encode(remote.encode()).decode()
    channel.exec_command(
        "python3 -c "
        + repr("import base64;exec(base64.b64decode(" + repr(remote_code) + "))")
    )
    channel.sendall(encoded.encode())
    channel.shutdown_write()
    stdout = channel.makefile("r").read().decode()
    stderr = channel.makefile_stderr("r").read().decode()
    status = channel.recv_exit_status()
    transport.close()
    if status != 0:
        raise RuntimeError(stderr.strip() or "Relay release registration failed")

    release = json.loads(stdout.strip().splitlines()[-1])
    assert release["sha256"].lower() == expected_hash
    assert int(release["size_bytes"]) == apk.stat().st_size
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
    print(f"published through relay: {download_url}")
    print(f"sha256: {expected_hash.upper()}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
