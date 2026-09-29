#!/usr/bin/env python3
from __future__ import annotations

import argparse
import base64
from datetime import datetime, timezone
import getpass
import hashlib
import os
from pathlib import Path
import re
import secrets
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import time
from urllib.request import urlopen


ENV_PATH = Path("/etc/moongate-backend/backend.env")
SERVICE = "moongate-backend"


def password_hash(password: str, iterations: int = 310_000) -> str:
    salt = secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, iterations)
    return "pbkdf2_sha256${}${}${}".format(
        iterations,
        base64.urlsafe_b64encode(salt).decode().rstrip("="),
        base64.urlsafe_b64encode(digest).decode().rstrip("="),
    )


def values(lines: list[str]) -> dict[str, str]:
    result: dict[str, str] = {}
    for line in lines:
        if "=" in line and not line.lstrip().startswith("#"):
            key, value = line.rstrip("\n").split("=", 1)
            result[key] = value
    return result


def update(lines: list[str], replacements: dict[str, str]) -> list[str]:
    pending = dict(replacements)
    result: list[str] = []
    for line in lines:
        key = line.split("=", 1)[0] if "=" in line else ""
        if key in pending and not line.lstrip().startswith("#"):
            result.append(f"{key}={pending.pop(key)}\n")
        else:
            result.append(line)
    if pending:
        if result and result[-1].strip():
            result.append("\n")
        result.extend(f"{key}={value}\n" for key, value in pending.items())
    return result


def restart_and_wait() -> None:
    subprocess.run(["systemctl", "restart", SERVICE], check=True)
    for _ in range(20):
        try:
            with urlopen("http://127.0.0.1:9080/health", timeout=2) as response:
                if response.status == 200:
                    return
        except OSError:
            time.sleep(1)
    raise RuntimeError("Backend health check did not recover")


def main() -> None:
    parser = argparse.ArgumentParser(description="Provision the MoonGate owner account")
    parser.add_argument("email")
    parser.add_argument("username")
    parser.add_argument(
        "--password-hash-stdin",
        action="store_true",
        help="Read an already generated MoonGate PBKDF2 hash from standard input.",
    )
    args = parser.parse_args()
    email = args.email.strip().lower()
    username = args.username.strip().lower()
    if os.geteuid() != 0:
        raise SystemExit("Run this command as root.")
    if not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", email):
        raise SystemExit("Invalid email address.")
    if not re.fullmatch(r"[a-z0-9][a-z0-9_.-]{2,31}", username):
        raise SystemExit("Invalid username.")
    if args.password_hash_stdin:
        encoded_password = sys.stdin.readline().strip()
        if not re.fullmatch(r"pbkdf2_sha256\$310000\$[A-Za-z0-9_-]+\$[A-Za-z0-9_-]+", encoded_password):
            raise SystemExit("Invalid MoonGate password hash.")
    else:
        password = getpass.getpass("Owner password: ")
        confirmation = getpass.getpass("Repeat owner password: ")
        if password != confirmation:
            raise SystemExit("Passwords do not match.")
        if not 10 <= len(password) <= 128:
            raise SystemExit("Password must contain between 10 and 128 characters.")
        encoded_password = password_hash(password)
        password = ""
        confirmation = ""

    current_lines = ENV_PATH.read_text(encoding="utf-8").splitlines(keepends=True)
    current_values = values(current_lines)
    permanent = {
        item.strip().lower()
        for item in current_values.get("MOONVPN_PERMANENT_PLUS_EMAILS", "").split(",")
        if item.strip()
    }
    previous_owner = current_values.get("MOONVPN_OWNER_EMAIL", "").strip().lower()
    if previous_owner and previous_owner != email:
        permanent.discard(previous_owner)
    db_path = current_values.get("MOONGATE_DB_PATH", "/var/lib/moongate-backend/moongate.db")
    if Path(db_path).is_file():
        connection = sqlite3.connect(db_path)
        row = connection.execute("SELECT email FROM users WHERE username=?", (username,)).fetchone()
        connection.close()
        if row and row[0].lower() != email:
            permanent.discard(row[0].lower())
    permanent.add(email)
    replacements = {
        "MOONVPN_OWNER_EMAIL": email,
        "MOONVPN_OWNER_USERNAME": username,
        "MOONVPN_OWNER_PASSWORD_HASH": encoded_password,
        "MOONVPN_PERMANENT_PLUS_EMAILS": ",".join(sorted(permanent)),
    }
    encoded_password = ""

    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    backup = ENV_PATH.with_name(f"backend.env.before-owner-{stamp}")
    shutil.copy2(ENV_PATH, backup)
    fd, temporary_name = tempfile.mkstemp(prefix="backend.env.", dir=ENV_PATH.parent)
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as handle:
            handle.writelines(update(current_lines, replacements))
            handle.flush()
            os.fsync(handle.fileno())
        os.chmod(temporary_name, 0o600)
        shutil.chown(temporary_name, user="root", group="moongate")
        os.replace(temporary_name, ENV_PATH)
        restart_and_wait()

        db_path = values(ENV_PATH.read_text(encoding="utf-8").splitlines(keepends=True)).get(
            "MOONGATE_DB_PATH", "/var/lib/moongate-backend/moongate.db"
        )
        connection = sqlite3.connect(db_path)
        row = connection.execute(
            "SELECT username, role, email_verified_at, disabled_at FROM users WHERE email=?",
            (email,),
        ).fetchone()
        connection.close()
        if not row or row[0] != username or row[1] != "admin" or not row[2] or row[3]:
            raise RuntimeError("Owner account verification failed")
    except Exception:
        if os.path.exists(temporary_name):
            os.unlink(temporary_name)
        shutil.copy2(backup, ENV_PATH)
        restart_and_wait()
        raise

    print(f"Owner account {username} is active and verified.")


if __name__ == "__main__":
    main()
