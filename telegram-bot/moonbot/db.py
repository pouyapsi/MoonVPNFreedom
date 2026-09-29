"""
SQLite storage for the bot.

One file, WAL mode, foreign keys on — the same shape the backend uses, so an
operator already knows how to back it up (`sqlite3 moonbot.db ".backup out.db"`).

Money is stored as integer cents and TON as integer nanotons. No float ever
touches a balance: 0.1 + 0.2 is not 0.3 and a wallet does not forgive that.
"""
from __future__ import annotations

import contextlib
import os
import sqlite3
from collections.abc import Iterator
from datetime import datetime, timedelta, timezone
from typing import Any

from . import config


def utc_now() -> datetime:
    return datetime.now(timezone.utc)


def iso(moment: datetime) -> str:
    return moment.isoformat()


def parse(value: str) -> datetime:
    return datetime.fromisoformat(value)


@contextlib.contextmanager
def db() -> Iterator[sqlite3.Connection]:
    path = config.db_path()
    parent = os.path.dirname(path)
    if parent:
        os.makedirs(parent, exist_ok=True)
    connection = sqlite3.connect(path, timeout=30, isolation_level=None)
    connection.row_factory = sqlite3.Row
    try:
        connection.execute("PRAGMA journal_mode=WAL")
        connection.execute("PRAGMA foreign_keys=ON")
        connection.execute("PRAGMA busy_timeout=30000")
        connection.execute("BEGIN")
        yield connection
        connection.execute("COMMIT")
    except BaseException:
        with contextlib.suppress(sqlite3.Error):
            connection.execute("ROLLBACK")
        raise
    finally:
        connection.close()


SCHEMA = (
    # ---- accounts ----
    """CREATE TABLE IF NOT EXISTS users (
        telegram_id   INTEGER PRIMARY KEY,
        username      TEXT    NOT NULL DEFAULT '',
        first_name    TEXT    NOT NULL DEFAULT '',
        language      TEXT    NOT NULL DEFAULT 'fa',
        role          TEXT    NOT NULL DEFAULT 'user',
        blocked_at    TEXT,
        email         TEXT    NOT NULL DEFAULT '',
        ai_credits    INTEGER NOT NULL DEFAULT 0,
        created_at    TEXT    NOT NULL,
        last_seen_at  TEXT    NOT NULL
    )""",
    # ---- catalogue, editable from inside Telegram ----
    """CREATE TABLE IF NOT EXISTS products (
        id            TEXT PRIMARY KEY,
        kind          TEXT    NOT NULL,
        title_fa      TEXT    NOT NULL,
        title_en      TEXT    NOT NULL DEFAULT '',
        description   TEXT    NOT NULL DEFAULT '',
        price_cents   INTEGER NOT NULL,
        duration_days INTEGER NOT NULL DEFAULT 0,
        credits       INTEGER NOT NULL DEFAULT 0,
        stock         INTEGER NOT NULL DEFAULT -1,
        enabled       INTEGER NOT NULL DEFAULT 1,
        sort_order    INTEGER NOT NULL DEFAULT 100,
        payload       TEXT    NOT NULL DEFAULT '',
        created_at    TEXT    NOT NULL,
        updated_at    TEXT    NOT NULL
    )""",
    # ---- payment methods: shape is code, state is data ----
    """CREATE TABLE IF NOT EXISTS payment_methods (
        id           TEXT PRIMARY KEY,
        kind         TEXT    NOT NULL,
        network      TEXT    NOT NULL DEFAULT '',
        address      TEXT    NOT NULL DEFAULT '',
        instructions TEXT    NOT NULL DEFAULT '',
        enabled      INTEGER NOT NULL DEFAULT 0,
        sort_order   INTEGER NOT NULL DEFAULT 100,
        updated_at   TEXT    NOT NULL
    )""",
    # ---- orders ----
    """CREATE TABLE IF NOT EXISTS orders (
        id           TEXT PRIMARY KEY,
        telegram_id  INTEGER REFERENCES users(telegram_id) ON DELETE SET NULL,
        product_id   TEXT    NOT NULL,
        product_kind TEXT    NOT NULL,
        title        TEXT    NOT NULL,
        method_id    TEXT    NOT NULL DEFAULT '',
        price_cents  INTEGER NOT NULL,
        amount_nano  INTEGER NOT NULL DEFAULT 0,
        rate_usd     TEXT    NOT NULL DEFAULT '0',
        memo         TEXT    NOT NULL,
        status       TEXT    NOT NULL DEFAULT 'pending',
        card_last4   TEXT    NOT NULL DEFAULT '',
        reference    TEXT    NOT NULL DEFAULT '',
        tx_hash      TEXT    NOT NULL DEFAULT '',
        delivery     TEXT    NOT NULL DEFAULT '',
        admin_note   TEXT    NOT NULL DEFAULT '',
        reviewed_by  INTEGER,
        reviewed_at  TEXT,
        created_at   TEXT    NOT NULL,
        expires_at   TEXT    NOT NULL
    )""",
    # A settled on-chain transaction may fund exactly one order. The UNIQUE index
    # is the guard, not the code path that checks first: two concurrent /paid taps
    # would both pass a SELECT and only one can win an INSERT.
    """CREATE TABLE IF NOT EXISTS settled_payments (
        tx_hash    TEXT PRIMARY KEY,
        order_id   TEXT NOT NULL UNIQUE,
        amount_nano INTEGER NOT NULL,
        settled_at TEXT NOT NULL
    )""",
    # ---- AI usage ledger ----
    """CREATE TABLE IF NOT EXISTS ai_usage (
        id            INTEGER PRIMARY KEY AUTOINCREMENT,
        telegram_id   INTEGER NOT NULL,
        model         TEXT    NOT NULL,
        input_tokens  INTEGER NOT NULL DEFAULT 0,
        output_tokens INTEGER NOT NULL DEFAULT 0,
        credits       INTEGER NOT NULL DEFAULT 0,
        created_at    TEXT    NOT NULL
    )""",
    # ---- conversation state: one row per chat, so a restart forgets nothing ----
    """CREATE TABLE IF NOT EXISTS chat_state (
        telegram_id INTEGER PRIMARY KEY,
        step        TEXT NOT NULL DEFAULT '',
        context     TEXT NOT NULL DEFAULT '',
        updated_at  TEXT NOT NULL
    )""",
    # ---- long-poll offset and other single values ----
    """CREATE TABLE IF NOT EXISTS bot_state (
        key   TEXT PRIMARY KEY,
        value TEXT NOT NULL
    )""",
    "CREATE INDEX IF NOT EXISTS idx_orders_user ON orders(telegram_id, created_at DESC)",
    "CREATE INDEX IF NOT EXISTS idx_orders_status ON orders(status, created_at DESC)",
    "CREATE INDEX IF NOT EXISTS idx_orders_memo ON orders(memo)",
    "CREATE INDEX IF NOT EXISTS idx_usage_user ON ai_usage(telegram_id, created_at DESC)",
)


def initialize() -> None:
    """Creates the schema, then seeds methods and products. Safe to repeat."""
    from . import panels, payments, products

    with db() as connection:
        for statement in SCHEMA:
            connection.execute(statement)
        connection.execute(panels.SCHEMA)

        # Late-added columns go here, one ALTER each, ignoring only "already there".
        for table, column, definition in (
            ("users", "email", "TEXT NOT NULL DEFAULT ''"),
            ("users", "backend_user_id", "TEXT NOT NULL DEFAULT ''"),
            ("orders", "delivery", "TEXT NOT NULL DEFAULT ''"),
            # Panel provisioning: how much traffic a plan carries, which panel it
            # is minted on, and what the panel called the account it created.
            ("products", "traffic_gb", "INTEGER NOT NULL DEFAULT 0"),
            ("products", "panel_id", "TEXT NOT NULL DEFAULT ''"),
            ("orders", "panel_id", "TEXT NOT NULL DEFAULT ''"),
            ("orders", "panel_username", "TEXT NOT NULL DEFAULT ''"),
        ):
            try:
                connection.execute(f"ALTER TABLE {table} ADD COLUMN {column} {definition}")
            except sqlite3.OperationalError as error:
                if "duplicate column name" not in str(error).lower():
                    raise

        payments.seed_methods(connection)
        products.seed_products(connection)

        # The bootstrap ids are re-applied at every startup: an admin who blocked
        # themselves, or a database restored from before a promotion, still yields a
        # reachable administrator.
        now = iso(utc_now())
        for admin_id in config.bootstrap_admin_ids():
            connection.execute(
                """INSERT INTO users (telegram_id, role, created_at, last_seen_at)
                   VALUES (?, 'admin', ?, ?)
                   ON CONFLICT(telegram_id) DO UPDATE
                     SET role='admin', blocked_at=NULL""",
                (admin_id, now, now),
            )


# ---------------------------------------------------------------- users


def touch_user(update_from: dict[str, Any]) -> sqlite3.Row:
    """Upserts the sender and returns the stored row."""
    telegram_id = int(update_from["id"])
    username = str(update_from.get("username") or "")[:64]
    first_name = str(update_from.get("first_name") or "")[:64]
    now = iso(utc_now())
    with db() as connection:
        connection.execute(
            """INSERT INTO users (telegram_id, username, first_name, created_at, last_seen_at)
               VALUES (?, ?, ?, ?, ?)
               ON CONFLICT(telegram_id) DO UPDATE
                 SET username=excluded.username,
                     first_name=excluded.first_name,
                     last_seen_at=excluded.last_seen_at""",
            (telegram_id, username, first_name, now, now),
        )
        return connection.execute(
            "SELECT * FROM users WHERE telegram_id=?", (telegram_id,)
        ).fetchone()


def user_row(telegram_id: int) -> sqlite3.Row | None:
    with db() as connection:
        return connection.execute(
            "SELECT * FROM users WHERE telegram_id=?", (telegram_id,)
        ).fetchone()


def is_admin(telegram_id: int) -> bool:
    """
    Reads the role from the database on every call, never from a cache.

    Same rule as the backend's require_admin(): revoking admin has to take effect
    on the next tap, not on the next restart.
    """
    if telegram_id in config.bootstrap_admin_ids():
        return True
    row = user_row(telegram_id)
    return bool(row and row["role"] == "admin" and not row["blocked_at"])


def is_blocked(telegram_id: int) -> bool:
    if telegram_id in config.bootstrap_admin_ids():
        return False
    row = user_row(telegram_id)
    return bool(row and row["blocked_at"])


# ---------------------------------------------------------------- state


def set_step(telegram_id: int, step: str, context: str = "") -> None:
    with db() as connection:
        connection.execute(
            """INSERT INTO chat_state (telegram_id, step, context, updated_at)
               VALUES (?, ?, ?, ?)
               ON CONFLICT(telegram_id) DO UPDATE
                 SET step=excluded.step, context=excluded.context,
                     updated_at=excluded.updated_at""",
            (telegram_id, step, context, iso(utc_now())),
        )


def clear_step(telegram_id: int) -> None:
    set_step(telegram_id, "", "")


def get_step(telegram_id: int) -> tuple[str, str]:
    with db() as connection:
        row = connection.execute(
            "SELECT step, context, updated_at FROM chat_state WHERE telegram_id=?",
            (telegram_id,),
        ).fetchone()
    if not row or not row["step"]:
        return "", ""
    # A half-finished wizard from yesterday is noise: it would swallow the next
    # plain message the user sends. Twenty minutes is longer than any step here.
    if parse(row["updated_at"]) + timedelta(minutes=20) < utc_now():
        clear_step(telegram_id)
        return "", ""
    return row["step"], row["context"]


def state_get(key: str, default: str = "") -> str:
    with db() as connection:
        row = connection.execute("SELECT value FROM bot_state WHERE key=?", (key,)).fetchone()
    return row["value"] if row else default


def state_set(key: str, value: str) -> None:
    with db() as connection:
        connection.execute(
            """INSERT INTO bot_state (key, value) VALUES (?, ?)
               ON CONFLICT(key) DO UPDATE SET value=excluded.value""",
            (key, value),
        )
