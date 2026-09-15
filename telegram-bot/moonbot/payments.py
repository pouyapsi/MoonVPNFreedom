"""
Payment methods for the bot.

Same split as the backend's payments.py: this module holds the *shape* of every
method (how it settles, what network it is on, where it sits in the list) while
the address, the instructions and the on/off switch live in `payment_methods` and
are edited from inside Telegram.

Crypto first, on purpose: TON is enabled by default and sorts to the top, because
it settles without a human and without an Iranian gateway. Everything else is off
until an admin fills in an address.

`kind` decides how an order is settled:
  * ``onchain`` — the bot polls the chain and settles the order itself.
  * ``manual``  — the buyer submits a reference and an admin approves.
  * ``stars``   — Telegram Stars, settled by Telegram's own invoice callback.

Nothing here is a secret. A receiving address is public by nature; a card number
is typed by the admin at runtime and never committed.
"""
from __future__ import annotations

import sqlite3
from datetime import datetime, timezone
from typing import Any, Literal, NamedTuple

MethodKind = Literal["onchain", "manual", "stars"]


class MethodDefault(NamedTuple):
    id: str
    kind: MethodKind
    network: str
    sort_order: int
    enabled_by_default: bool = False
    # Nanotons per unit are only meaningful for TON itself; every other on-chain
    # method is quoted from its own USD rate at order time.
    native_ton: bool = False


METHOD_DEFAULTS: tuple[MethodDefault, ...] = (
    MethodDefault("ton", "onchain", "TON", 10, enabled_by_default=True, native_ton=True),
    MethodDefault("usdt-trc20", "onchain", "TRON (TRC20)", 20),
    MethodDefault("usdt-bep20", "onchain", "BNB Smart Chain (BEP20)", 30),
    MethodDefault("usdt-ton", "onchain", "TON (Jetton)", 40),
    MethodDefault("btc", "onchain", "Bitcoin", 50),
    MethodDefault("trx", "onchain", "TRON", 60),
    MethodDefault("stars", "stars", "Telegram Stars", 70),
    MethodDefault("card-to-card", "manual", "", 80),
    MethodDefault("perfect-money", "manual", "Perfect Money", 90),
    MethodDefault("rial-gateway", "manual", "", 100),
)

DEFAULTS_BY_ID: dict[str, MethodDefault] = {m.id: m for m in METHOD_DEFAULTS}
METHOD_IDS = frozenset(DEFAULTS_BY_ID)

# Only TON is settled automatically today. The others are seeded so an admin can
# publish an address and approve manually; claiming automatic settlement for a
# chain the bot does not poll would silently accept unpaid orders.
AUTO_SETTLED = frozenset({"ton"})


def seed_methods(connection: sqlite3.Connection) -> None:
    """
    Inserts any missing method and re-applies the policy fields.

    `kind`, `network` and `sort_order` are policy and are overwritten at every
    startup. `address`, `instructions` and `enabled` belong to the admin and are
    never touched here — that is the whole point of the split.
    """
    now = datetime.now(timezone.utc).isoformat()
    for default in METHOD_DEFAULTS:
        connection.execute(
            """INSERT INTO payment_methods
                 (id, kind, network, address, instructions, enabled, sort_order, updated_at)
               VALUES (?, ?, ?, '', '', ?, ?, ?)
               ON CONFLICT(id) DO UPDATE
                 SET kind=excluded.kind,
                     network=excluded.network,
                     sort_order=excluded.sort_order""",
            (
                default.id,
                default.kind,
                default.network,
                1 if default.enabled_by_default else 0,
                default.sort_order,
                now,
            ),
        )


def method_row(connection: sqlite3.Connection, method_id: str) -> sqlite3.Row | None:
    return connection.execute(
        "SELECT * FROM payment_methods WHERE id=?", (method_id.strip().lower(),)
    ).fetchone()


def all_methods(connection: sqlite3.Connection) -> list[sqlite3.Row]:
    return connection.execute(
        "SELECT * FROM payment_methods ORDER BY sort_order, id"
    ).fetchall()


def usable(row: Any) -> bool:
    """
    True when a buyer may actually pay with this method right now.

    An enabled method with no address is not usable: showing it would produce an
    order the buyer cannot pay. Stars need no address — Telegram is the address.
    """
    default = DEFAULTS_BY_ID.get(row["id"])
    if default is None or not row["enabled"]:
        return False
    if default.kind == "stars":
        return True
    return bool((row["address"] or "").strip())


def buyer_methods(connection: sqlite3.Connection) -> list[sqlite3.Row]:
    return [row for row in all_methods(connection) if usable(row)]


def kind_of(method_id: str) -> MethodKind | None:
    default = DEFAULTS_BY_ID.get(method_id.strip().lower())
    return default.kind if default else None


def is_auto_settled(method_id: str) -> bool:
    return method_id.strip().lower() in AUTO_SETTLED
