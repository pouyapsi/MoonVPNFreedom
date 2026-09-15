"""Publish one APK through the authenticated MoonGate release API."""
from __future__ import annotations

import argparse
import getpass
import hashlib
from pathlib import Path

import requests


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("apk", type=Path)
    parser.add_argument("--base-url", default="https://moongate.digshop.org")
    parser.add_argument("--username", required=True)
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--version-code", type=int, required=True)
    args = parser.parse_args()
    password = getpass.getpass("Owner account password: ")
    expected_hash = hashlib.sha256(args.apk.read_bytes()).hexdigest()

    session = requests.Session()
    login = session.post(
        f"{args.base_url}/v1/auth/login",
        json={"identifier": args.username, "password": password},
        timeout=30,
    )
    login.raise_for_status()
    token = login.json()["token"]
    with args.apk.open("rb") as source:
        published = session.post(
            f"{args.base_url}/v1/admin/releases",
            headers={"Authorization": f"Bearer {token}"},
            data={
                "version_name": args.version_name,
                "version_code": str(args.version_code),
                "release_notes_fa": "اصلاح تشخیص ساب و قرارداد libXray برای VPN داخلی خودکار.",
                "release_notes_en": "Fixed subscription import and libXray contract for automatic built-in VPN.",
            },
            files={"file": (args.apk.name, source, "application/vnd.android.package-archive")},
            timeout=600,
        )
    published.raise_for_status()
    release = published.json()
    assert release["sha256"].lower() == expected_hash
    assert int(release["size_bytes"]) == args.apk.stat().st_size

    current = session.get(f"{args.base_url}/v1/releases/current", timeout=30)
    current.raise_for_status()
    current_release = current.json()
    assert current_release["download_url"] == release["download_url"]
    assert current_release["sha256"].lower() == expected_hash
    assert int(current_release["size_bytes"]) == args.apk.stat().st_size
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
