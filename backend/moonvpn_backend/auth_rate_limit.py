"""Persistent account-level limits for password and signup requests."""

import hashlib
import hmac
import sqlite3
import time


def initialize(connection: sqlite3.Connection) -> None:
    connection.execute(
        """CREATE TABLE IF NOT EXISTS auth_request_limits (
            action TEXT NOT NULL,
            identity_hash TEXT NOT NULL,
            window_started INTEGER NOT NULL,
            attempts INTEGER NOT NULL,
            PRIMARY KEY (action, identity_hash)
        )"""
    )


def identity_key(secret: bytes, action: str, identity: str) -> str:
    value = f"{action}:{identity.strip().lower()}".encode()
    return hmac.new(secret, value, hashlib.sha256).hexdigest()


def check(
    connection: sqlite3.Connection,
    action: str,
    key: str,
    max_attempts: int,
    window_seconds: int,
    now: int | None = None,
) -> int:
    """Return wait seconds when the current window has exhausted its allowance."""
    now = int(time.time()) if now is None else now
    row = connection.execute(
        "SELECT window_started, attempts FROM auth_request_limits WHERE action=? AND identity_hash=?",
        (action, key),
    ).fetchone()
    if row is None or now >= row["window_started"] + window_seconds:
        return 0
    if row["attempts"] < max_attempts:
        return 0
    return max(1, row["window_started"] + window_seconds - now)


def record(
    connection: sqlite3.Connection,
    action: str,
    key: str,
    window_seconds: int,
    now: int | None = None,
) -> None:
    now = int(time.time()) if now is None else now
    row = connection.execute(
        "SELECT window_started, attempts FROM auth_request_limits WHERE action=? AND identity_hash=?",
        (action, key),
    ).fetchone()
    if row is None or now >= row["window_started"] + window_seconds:
        connection.execute(
            """INSERT INTO auth_request_limits (action, identity_hash, window_started, attempts)
               VALUES (?, ?, ?, 1)
               ON CONFLICT(action, identity_hash) DO UPDATE SET
               window_started=excluded.window_started, attempts=1""",
            (action, key, now),
        )
    else:
        connection.execute(
            "UPDATE auth_request_limits SET attempts=attempts+1 WHERE action=? AND identity_hash=?",
            (action, key),
        )


def clear(connection: sqlite3.Connection, action: str, key: str) -> None:
    connection.execute(
        "DELETE FROM auth_request_limits WHERE action=? AND identity_hash=?", (action, key)
    )
