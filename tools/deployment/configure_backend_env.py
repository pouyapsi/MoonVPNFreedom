"""Create or update backend.env without placing plaintext credentials on disk."""
from __future__ import annotations

import base64
import hashlib
import os
import secrets
import sys
from pathlib import Path


def password_hash(password: str) -> str:
    iterations = 310_000
    salt = secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, iterations)
    return "pbkdf2_sha256${}${}${}".format(
        iterations,
        base64.urlsafe_b64encode(salt).decode(),
        base64.urlsafe_b64encode(digest).decode(),
    )


def random_key() -> str:
    return base64.urlsafe_b64encode(os.urandom(32)).decode()


def read_values(path: Path) -> tuple[list[str], dict[str, str]]:
    lines = path.read_text(encoding="utf-8").splitlines() if path.exists() else []
    values: dict[str, str] = {}
    for line in lines:
        if line and not line.lstrip().startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            values[key.strip()] = value
    return lines, values


def write_values(path: Path, lines: list[str], updates: dict[str, str]) -> None:
    emitted: set[str] = set()
    output: list[str] = []
    for line in lines:
        if line and not line.lstrip().startswith("#") and "=" in line:
            key = line.split("=", 1)[0].strip()
            if key in updates:
                output.append(f"{key}={updates[key]}")
                emitted.add(key)
                continue
        output.append(line)
    for key, value in updates.items():
        if key not in emitted:
            output.append(f"{key}={value}")
    temporary = path.with_suffix(".tmp")
    temporary.write_text("\n".join(output).rstrip() + "\n", encoding="utf-8")
    os.chmod(temporary, 0o600)
    temporary.replace(path)


def main() -> int:
    if len(sys.argv) != 4:
        raise SystemExit("usage: configure_backend_env.py PATH OWNER_EMAIL OWNER_USERNAME")
    path = Path(sys.argv[1])
    owner_email = sys.argv[2].strip().lower()
    owner_username = sys.argv[3].strip().lower()
    owner_password = sys.stdin.readline().rstrip("\n")
    if len(owner_password) < 10:
        raise SystemExit("owner password is too short")

    path.parent.mkdir(mode=0o750, parents=True, exist_ok=True)
    lines, values = read_values(path)
    updates = {
        "MOONVPN_MASTER_KEY": values.get("MOONVPN_MASTER_KEY") or random_key(),
        "MOONVPN_TOKEN_KEY": values.get("MOONVPN_TOKEN_KEY") or random_key(),
        "MOONVPN_DEVICE_HASH_KEY": values.get("MOONVPN_DEVICE_HASH_KEY") or random_key(),
        "MOONGATE_DB_PATH": "/var/lib/moongate-backend/moongate.db",
        "MOONGATE_RELEASE_DIR": "/var/lib/moongate-backend/releases",
        "MOONGATE_ACME_WEBROOT": "/var/www/acme",
        "MOONVPN_PERMANENT_PLUS_EMAILS": owner_email,
        "MOONVPN_OWNER_USERNAME": owner_username,
        "MOONVPN_OWNER_PASSWORD_HASH": password_hash(owner_password),
        "MOONGATE_REQUIRE_EMAIL_VERIFICATION": "false",
        "MOONVPN_ALLOW_TEST_INTEGRITY": "false",
    }
    write_values(path, lines, updates)
    print("backend environment updated; email verification is temporarily disabled")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
