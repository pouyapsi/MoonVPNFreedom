from __future__ import annotations

import base64
import os
from pathlib import Path
import sqlite3
import tempfile


with tempfile.TemporaryDirectory() as temporary:
    root = Path(temporary)
    os.environ["MOONGATE_DB_PATH"] = str(root / "moongate.db")
    os.environ["MOONGATE_RELEASE_DIR"] = str(root / "releases")
    os.environ["MOONVPN_MASTER_KEY"] = base64.urlsafe_b64encode(b"m" * 32).decode()
    os.environ["MOONVPN_TOKEN_KEY"] = base64.urlsafe_b64encode(b"t" * 32).decode()
    os.environ["MOONVPN_DEVICE_HASH_KEY"] = base64.urlsafe_b64encode(b"d" * 32).decode()
    os.environ["MOONVPN_OWNER_EMAIL"] = "old-owner@example.com"
    os.environ["MOONVPN_OWNER_USERNAME"] = "owner"
    os.environ["MOONVPN_OWNER_PASSWORD_HASH"] = "pbkdf2_sha256$310000$c2FsdA$ZGlnZXN0"
    os.environ["MOONVPN_PERMANENT_PLUS_EMAILS"] = "old-owner@example.com"

    from moonvpn_backend import main

    main.initialize_database()
    with main.db() as connection:
        before = connection.execute(
            "SELECT id FROM users WHERE email='old-owner@example.com'"
        ).fetchone()["id"]
        connection.execute(
            "INSERT INTO support_messages (id,user_id,sender,text,created_at) VALUES ('m',?,'user','hello','2026-01-01T00:00:00+00:00')",
            (before,),
        )

    main.OWNER_EMAIL = "new-owner@example.com"
    main.PERMANENT_PLUS_EMAILS = {main.OWNER_EMAIL}
    main.OWNER_PASSWORD_HASH = "pbkdf2_sha256$310000$bmV3c2FsdA$bmV3ZGlnZXN0"
    main.initialize_database()

    connection = sqlite3.connect(main.DB_PATH)
    connection.row_factory = sqlite3.Row
    owner = connection.execute(
        "SELECT id,email,username,role,email_verified_at,disabled_at FROM users WHERE username='owner'"
    ).fetchone()
    message = connection.execute("SELECT user_id FROM support_messages WHERE id='m'").fetchone()
    assert owner["id"] == before
    assert owner["email"] == "new-owner@example.com"
    assert owner["role"] == "admin"
    assert owner["email_verified_at"]
    assert owner["disabled_at"] is None
    assert message["user_id"] == before
    assert connection.execute("SELECT COUNT(*) FROM users").fetchone()[0] == 1
    connection.close()

print("owner email migration: ok")
