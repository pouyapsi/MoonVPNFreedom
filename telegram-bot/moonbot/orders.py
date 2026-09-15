"""
Orders: creation, settlement and delivery.

Kept separate from the handlers so the money path can be tested without a
Telegram token — `tests/selfcheck.py` drives these functions directly.

Delivery is idempotent by status: `deliver()` refuses to run on an order that is
already `delivered`, so a double tap, a retry after a network error and an admin
approving twice all grant exactly once.
"""
from __future__ import annotations

import logging
import re
import secrets
import sqlite3
from datetime import timedelta
from typing import NamedTuple

from . import chain, db, moongate, panels, payments, products, strings

log = logging.getLogger("moonbot.orders")

# An on-chain quote is a rate snapshot, so it cannot stay open long. A manual
# transfer needs a human on both ends and gets two days.
ONCHAIN_WINDOW = timedelta(minutes=45)
MANUAL_WINDOW = timedelta(days=2)
STARS_WINDOW = timedelta(hours=6)

OPEN_STATUSES = ("pending", "awaiting_review")

EMAIL_RE = re.compile(r"^[^@\s]+@[^@\s.]+\.[^@\s]{2,}$")

# 100 Stars ≈ 1 USD at Telegram's current rate. A setting rather than a constant
# would drift out of sync with Telegram's own pricing page, so it is derived and
# rounded up: never charge less than the USD price.
STARS_PER_USD = 100


class OrderError(RuntimeError):
    """A refusal that is safe to show the buyer verbatim."""


class Quote(NamedTuple):
    amount_nano: int
    rate_usd: float


def normalize_digits(value: str) -> str:
    """
    Rewrites Persian (۰-۹) and Arabic-Indic (٠-٩) digits as ASCII.

    A Persian keyboard produces Persian digits, so a card's last four and an
    amount must be normalised before any comparison with an ASCII pattern.
    """
    return value.replace("‏", "").replace("‎", "").translate(
        {0x06F0 + n: 0x30 + n for n in range(10)} | {0x0660 + n: 0x30 + n for n in range(10)}
    )


def valid_email(value: str) -> bool:
    return bool(EMAIL_RE.match(value.strip().lower())) and len(value.strip()) <= 254


# ---------------------------------------------------------------- creation


def open_order(connection: sqlite3.Connection, telegram_id: int) -> sqlite3.Row | None:
    """The buyer's newest order that has not expired and is not finished."""
    row = connection.execute(
        f"""SELECT * FROM orders
            WHERE telegram_id=? AND status IN ({','.join('?' * len(OPEN_STATUSES))})
            ORDER BY created_at DESC LIMIT 1""",
        (telegram_id, *OPEN_STATUSES),
    ).fetchone()
    if row is None:
        return None
    if row["status"] == "pending" and db.parse(row["expires_at"]) <= db.utc_now():
        connection.execute("UPDATE orders SET status='expired' WHERE id=?", (row["id"],))
        return None
    return row


def create(
    connection: sqlite3.Connection,
    telegram_id: int,
    product: sqlite3.Row,
    method: sqlite3.Row,
) -> sqlite3.Row:
    """
    Creates one order. Raises OrderError for anything the buyer can fix.

    Stock is decremented here, not at delivery: two buyers racing for the last
    unit must not both get an order they cannot be given.
    """
    if not product["enabled"] or product["stock"] == 0:
        raise OrderError("این محصول در حال حاضر موجود نیست.")
    if not payments.usable(method):
        raise OrderError(strings.NO_METHODS)

    existing = open_order(connection, telegram_id)
    if existing is not None:
        raise OrderError(strings.ORDER_ALREADY_OPEN)

    kind = method["kind"]
    amount_nano, rate = 0, 0.0
    if kind == "onchain":
        try:
            amount_nano, rate = chain.quote_nano(product["price_cents"], method["id"])
        except chain.RateUnavailable as error:
            log.warning("rate unavailable for %s: %s", method["id"], error)
            raise OrderError(strings.RATE_UNAVAILABLE) from error
        window = ONCHAIN_WINDOW
    elif kind == "stars":
        window = STARS_WINDOW
    else:
        window = MANUAL_WINDOW

    now = db.utc_now()
    order_id = secrets.token_hex(8)
    memo = f"MG-{secrets.token_hex(4).upper()}"
    connection.execute(
        """INSERT INTO orders
             (id, telegram_id, product_id, product_kind, title, method_id,
              price_cents, amount_nano, rate_usd, memo, status, created_at, expires_at)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'pending', ?, ?)""",
        (
            order_id, telegram_id, product["id"], product["kind"], product["title_fa"],
            method["id"], product["price_cents"], amount_nano, str(rate), memo,
            db.iso(now), db.iso(now + window),
        ),
    )
    if product["stock"] > 0:
        connection.execute(
            "UPDATE products SET stock=stock-1 WHERE id=? AND stock > 0", (product["id"],)
        )
    return connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()


def release_stock(connection: sqlite3.Connection, order: sqlite3.Row) -> None:
    """Returns the held unit when an order is cancelled, expires or is rejected."""
    connection.execute(
        "UPDATE products SET stock=stock+1 WHERE id=? AND stock >= 0", (order["product_id"],)
    )


def cancel(connection: sqlite3.Connection, order: sqlite3.Row) -> None:
    connection.execute("UPDATE orders SET status='cancelled' WHERE id=?", (order["id"],))
    release_stock(connection, order)


def stars_price(price_cents: int) -> int:
    import math

    return max(1, math.ceil(price_cents / 100 * STARS_PER_USD))


# ---------------------------------------------------------------- settlement


def settle_onchain(connection: sqlite3.Connection, order: sqlite3.Row) -> str:
    """
    Checks the chain for this order's payment.

    Returns "paid", "pending" or "expired". Raises chain.ChainUnavailable when the
    explorer is down, which the caller reports as a temporary condition rather
    than as "not paid" — telling a buyer who did pay that they did not is worse
    than asking them to try again.
    """
    if order["status"] in {"paid", "delivered"}:
        return "paid"
    if db.parse(order["expires_at"]) <= db.utc_now():
        connection.execute("UPDATE orders SET status='expired' WHERE id=?", (order["id"],))
        release_stock(connection, order)
        return "expired"
    if not payments.is_auto_settled(order["method_id"]):
        return "pending"

    found = chain.find_payment(order["memo"], order["amount_nano"])
    if found is None:
        return "pending"

    tx_hash, received = found
    if not chain.claim_payment(connection, tx_hash, order["id"], received):
        # The transaction already settled an order. If it settled *this* one, the
        # status below is already paid; if it settled another, this is a replay and
        # must not grant anything.
        settled = connection.execute(
            "SELECT order_id FROM settled_payments WHERE tx_hash=?", (tx_hash,)
        ).fetchone()
        if settled and settled["order_id"] == order["id"]:
            return "paid"
        return "pending"

    connection.execute(
        "UPDATE orders SET status='paid', tx_hash=? WHERE id=?", (tx_hash, order["id"])
    )
    return "paid"


def mark_paid_by_stars(connection: sqlite3.Connection, order_id: str, charge_id: str) -> None:
    connection.execute(
        "UPDATE orders SET status='paid', tx_hash=? WHERE id=? AND status='pending'",
        (charge_id, order_id),
    )


def submit_for_review(
    connection: sqlite3.Connection,
    order_id: str,
    *,
    card_last4: str = "",
    reference: str = "",
) -> None:
    connection.execute(
        """UPDATE orders SET status='awaiting_review', card_last4=?, reference=?
           WHERE id=? AND status='pending'""",
        (card_last4, reference, order_id),
    )


def approve(connection: sqlite3.Connection, order_id: str, admin_id: int, note: str = "") -> None:
    connection.execute(
        """UPDATE orders SET status='paid', reviewed_by=?, reviewed_at=?, admin_note=?
           WHERE id=? AND status='awaiting_review'""",
        (admin_id, db.iso(db.utc_now()), note, order_id),
    )


def reject(connection: sqlite3.Connection, order_id: str, admin_id: int, note: str = "") -> bool:
    cursor = connection.execute(
        """UPDATE orders SET status='rejected', reviewed_by=?, reviewed_at=?, admin_note=?
           WHERE id=? AND status='awaiting_review'""",
        (admin_id, db.iso(db.utc_now()), note, order_id),
    )
    if cursor.rowcount:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        if order:
            release_stock(connection, order)
        return True
    return False


# ---------------------------------------------------------------- delivery


class Delivered(NamedTuple):
    message: str
    needs_admin: bool = False
    # Why automatic delivery failed, for the admin's notice only. Never shown to
    # the buyer: "Marzban has no inbounds" is not their problem to read.
    error: str = ""


def deliver(connection: sqlite3.Connection, order: sqlite3.Row) -> Delivered:
    """
    Hands over what was bought. Idempotent: only a `paid` order is delivered.

    Returns the message for the buyer, and whether an admin still has to act (a
    VPN config to paste, or a MoonGate grant the API refused).
    """
    if order["status"] == "delivered":
        return Delivered(order["delivery"] or strings.PAID_OK)
    if order["status"] != "paid":
        return Delivered(strings.PAID_OK, needs_admin=True)

    kind = order["product_kind"]
    if kind == "ai":
        return _deliver_ai(connection, order)
    if kind == "moongate":
        return _deliver_moongate(connection, order)
    return _deliver_vpn(connection, order)


def _finish(connection: sqlite3.Connection, order_id: str, message: str) -> None:
    connection.execute(
        "UPDATE orders SET status='delivered', delivery=? WHERE id=?", (message, order_id)
    )


def _deliver_ai(connection: sqlite3.Connection, order: sqlite3.Row) -> Delivered:
    product = products.product_row(connection, order["product_id"])
    # A deleted product must still deliver: the credits are read back from the row
    # when it exists, and fall back to the price when it does not.
    credits = int(product["credits"]) if product else max(1, order["price_cents"] // 5)
    connection.execute(
        "UPDATE users SET ai_credits=ai_credits+? WHERE telegram_id=?",
        (credits, order["telegram_id"]),
    )
    balance = int(connection.execute(
        "SELECT ai_credits FROM users WHERE telegram_id=?", (order["telegram_id"],)
    ).fetchone()["ai_credits"])
    message = strings.DELIVER_AI.format(
        credits=strings.fa_digits(credits), balance=strings.fa_digits(balance)
    )
    _finish(connection, order["id"], message)
    return Delivered(message)


def _deliver_vpn(connection: sqlite3.Connection, order: sqlite3.Row) -> Delivered:
    """
    Mints a subscription on a panel with the product's duration and traffic.

    A stored `payload` still wins: an admin who pasted a fixed config wants that
    config handed over, and a plan configured that way should not silently start
    creating panel accounts. Panels are the path when there is no stored config.

    Every panel failure keeps the order `paid` and asks an admin to deliver by
    hand. A buyer's payment is never lost to a panel being down.
    """
    product = products.product_row(connection, order["product_id"])
    payload = (product["payload"] if product else "") or ""
    if payload.strip():
        message = strings.DELIVER_VPN.format(payload=payload.strip())
        _finish(connection, order["id"], message)
        return Delivered(message)

    panel = panels.resolve_panel(connection, product["panel_id"] if product else "")
    if panel is None:
        # No panel and no stored config: nothing to deliver automatically. Said
        # plainly so the admin knows which of the two to fix.
        return Delivered(strings.DELIVER_VPN_PENDING, needs_admin=True)

    days = int(product["duration_days"]) if product else 30
    traffic_gb = int(product["traffic_gb"]) if product else 0
    username = panels.make_username(order["telegram_id"])
    try:
        result = panels.provision(panel, username=username, days=days, traffic_gb=traffic_gb)
    except panels.PanelError as error:
        log.warning("panel %s failed for order %s: %s", panel["id"], order["id"], error)
        panels.record_result(connection, panel["id"], str(error))
        return Delivered(strings.DELIVER_VPN_PENDING, needs_admin=True, error=str(error))

    panels.record_result(connection, panel["id"])
    connection.execute(
        "UPDATE orders SET panel_id=?, panel_username=? WHERE id=?",
        (panel["id"], result.username, order["id"]),
    )
    message = strings.DELIVER_VPN_PANEL.format(
        payload=panels.delivery_text(result),
        days=strings.fa_digits(days),
        traffic=(
            strings.TRAFFIC_UNLIMITED if traffic_gb == 0
            else strings.TRAFFIC_GB.format(gb=strings.fa_digits(traffic_gb))
        ),
        expires=strings.fa_digits(result.expires_at.date().isoformat()),
    )
    _finish(connection, order["id"], message)
    return Delivered(message)


def _deliver_moongate(connection: sqlite3.Connection, order: sqlite3.Row) -> Delivered:
    user = connection.execute(
        "SELECT email FROM users WHERE telegram_id=?", (order["telegram_id"],)
    ).fetchone()
    email = (user["email"] if user else "") or ""
    product = products.product_row(connection, order["product_id"])
    days = int(product["duration_days"]) if product else 30

    if not email:
        return Delivered(strings.ASK_MOONGATE_EMAIL, needs_admin=True)
    if not moongate.configured():
        return Delivered(
            strings.DELIVER_MOONGATE_MANUAL.format(email=email), needs_admin=True
        )
    try:
        row = moongate.grant_plus(email, days)
    except moongate.AccountNotFound:
        return Delivered(strings.MOONGATE_UNKNOWN_EMAIL, needs_admin=True)
    except (moongate.MoonGateUnavailable, moongate.MoonGateNotConfigured) as error:
        log.warning("MoonGate grant failed for order %s: %s", order["id"], error)
        return Delivered(
            strings.DELIVER_MOONGATE_MANUAL.format(email=email), needs_admin=True
        )

    expires = str(row.get("plus_expires_at") or "")[:10]
    message = strings.DELIVER_MOONGATE_OK.format(
        email=email, expires=strings.fa_digits(expires or "—")
    )
    _finish(connection, order["id"], message)
    return Delivered(message)


# ---------------------------------------------------------------- maintenance


def expire_stale(connection: sqlite3.Connection) -> int:
    """
    Marks timed-out pending orders as expired and returns their held stock.

    Run from the poll loop rather than from a cron job: the bot is the only process
    that touches this database, so a second scheduler would need its own lock.
    """
    rows = connection.execute(
        "SELECT * FROM orders WHERE status='pending' AND expires_at <= ?",
        (db.iso(db.utc_now()),),
    ).fetchall()
    for row in rows:
        connection.execute("UPDATE orders SET status='expired' WHERE id=?", (row["id"],))
        release_stock(connection, row)
    return len(rows)
