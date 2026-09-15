"""
Product catalogue.

Three kinds, because delivery differs and nothing else does:
  * ``vpn``      — a filtershekan subscription. Delivery is a config text an admin
                   pastes on approval, or a link stored in `payload`.
  * ``moongate`` — Plus on the MoonGate app itself. Delivered by calling the
                   MoonGate admin API to extend the buyer's licence, which is why
                   this kind needs the buyer's account email.
  * ``ai``       — Claude API credits, spent through the bot's /ask command.

Seeds are inserted once and then belong to the admin: an existing row is never
overwritten, so editing a price in Telegram survives every restart. Adding a new
entry here makes it appear after a restart; removing one leaves the stored row
alone, because someone may already have bought it.
"""
from __future__ import annotations

import json
import re
import sqlite3
import unicodedata
from datetime import datetime, timezone
from typing import Any, NamedTuple

ProductKind = str  # "vpn" | "moongate" | "ai"

KINDS: tuple[str, ...] = ("vpn", "moongate", "ai")
# The Persian label per kind lives in strings.py with the rest of the prose.


class ProductSeed(NamedTuple):
    id: str
    kind: str
    title_fa: str
    title_en: str
    description: str
    price_cents: int
    duration_days: int = 0
    credits: int = 0
    traffic_gb: int = 0
    sort_order: int = 100


PRODUCT_SEEDS: tuple[ProductSeed, ...] = (
    ProductSeed(
        "vpn-1m", "vpn", "فیلترشکن — یک ماهه", "VPN — 1 month",
        "۵۰ گیگابایت ترافیک، دو دستگاه همزمان.", 300,
        duration_days=30, traffic_gb=50, sort_order=10,
    ),
    ProductSeed(
        "vpn-3m", "vpn", "فیلترشکن — سه ماهه", "VPN — 3 months",
        "۱۵۰ گیگابایت ترافیک، سه دستگاه همزمان.", 800,
        duration_days=90, traffic_gb=150, sort_order=20,
    ),
    ProductSeed(
        "vpn-12m", "vpn", "فیلترشکن — یک ساله", "VPN — 12 months",
        "ترافیک نامحدود، پنج دستگاه همزمان.", 2600,
        duration_days=365, traffic_gb=0, sort_order=30,
    ),
    ProductSeed(
        "moongate-plus-1m", "moongate", "MoonGate Plus — یک ماهه", "MoonGate Plus — 1 month",
        "فعال‌سازی Plus روی حساب MoonGate شما. نشانی ایمیل حساب لازم است.",
        399, duration_days=30, sort_order=40,
    ),
    ProductSeed(
        "moongate-plus-6m", "moongate", "MoonGate Plus — شش ماهه", "MoonGate Plus — 6 months",
        "فعال‌سازی Plus روی حساب MoonGate شما. نشانی ایمیل حساب لازم است.",
        1990, duration_days=183, sort_order=50,
    ),
    ProductSeed(
        "ai-100", "ai", "هوش مصنوعی Claude — ۱۰۰ اعتبار", "Claude AI — 100 credits",
        "پرسش و پاسخ با Claude داخل همین ربات.", 500, credits=100, sort_order=60,
    ),
    ProductSeed(
        "ai-500", "ai", "هوش مصنوعی Claude — ۵۰۰ اعتبار", "Claude AI — 500 credits",
        "پرسش و پاسخ با Claude داخل همین ربات.", 2000, credits=500, sort_order=70,
    ),
)


def seed_products(connection: sqlite3.Connection) -> None:
    """Inserts missing seeds. An existing row is left exactly as the admin left it."""
    now = datetime.now(timezone.utc).isoformat()
    for seed in PRODUCT_SEEDS:
        connection.execute(
            """INSERT INTO products
                 (id, kind, title_fa, title_en, description, price_cents,
                  duration_days, credits, traffic_gb, stock, enabled, sort_order,
                  payload, created_at, updated_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, -1, 1, ?, '', ?, ?)
               ON CONFLICT(id) DO NOTHING""",
            (
                seed.id, seed.kind, seed.title_fa, seed.title_en, seed.description,
                seed.price_cents, seed.duration_days, seed.credits, seed.traffic_gb,
                seed.sort_order, now, now,
            ),
        )


# ---------------------------------------------------------------- queries


def catalogue(connection: sqlite3.Connection, *, kind: str = "", only_enabled: bool = True) -> list[sqlite3.Row]:
    clauses, params = [], []
    if only_enabled:
        # stock < 0 means "unlimited"; stock 0 means sold out and is hidden.
        clauses.append("enabled=1 AND stock <> 0")
    if kind:
        clauses.append("kind=?")
        params.append(kind)
    where = f"WHERE {' AND '.join(clauses)}" if clauses else ""
    return connection.execute(
        f"SELECT * FROM products {where} ORDER BY sort_order, price_cents", params
    ).fetchall()


def product_row(connection: sqlite3.Connection, product_id: str) -> sqlite3.Row | None:
    return connection.execute(
        "SELECT * FROM products WHERE id=?", (product_id.strip(),)
    ).fetchone()


def kinds_available(connection: sqlite3.Connection) -> list[str]:
    rows = connection.execute(
        "SELECT DISTINCT kind FROM products WHERE enabled=1 AND stock <> 0"
    ).fetchall()
    present = {row["kind"] for row in rows}
    return [kind for kind in KINDS if kind in present]


# ---------------------------------------------------------------- editing


_SLUG_STRIP = re.compile(r"[^a-z0-9]+")


def slugify(value: str) -> str:
    """
    ASCII slug for a product id, so ids stay safe in a callback_data payload.

    Persian titles transliterate to nothing, so the caller must handle an empty
    result — `create_product` falls back to a random suffix rather than an id of
    "" that would collide with the next one.
    """
    folded = unicodedata.normalize("NFKD", value).encode("ascii", "ignore").decode()
    return _SLUG_STRIP.sub("-", folded.lower()).strip("-")[:32]


def create_product(connection: sqlite3.Connection, fields: dict[str, Any]) -> str:
    import secrets

    base = slugify(fields.get("title_en") or "") or slugify(fields.get("id") or "")
    product_id = base or f"item-{secrets.token_hex(3)}"
    if product_row(connection, product_id) is not None:
        product_id = f"{product_id}-{secrets.token_hex(2)}"

    now = datetime.now(timezone.utc).isoformat()
    connection.execute(
        """INSERT INTO products
             (id, kind, title_fa, title_en, description, price_cents, duration_days,
              credits, traffic_gb, panel_id, stock, enabled, sort_order, payload,
              created_at, updated_at)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
        (
            product_id,
            fields["kind"],
            fields["title_fa"],
            fields.get("title_en", ""),
            fields.get("description", ""),
            int(fields["price_cents"]),
            int(fields.get("duration_days", 0)),
            int(fields.get("credits", 0)),
            int(fields.get("traffic_gb", 0)),
            fields.get("panel_id", ""),
            int(fields.get("stock", -1)),
            1 if fields.get("enabled", True) else 0,
            int(fields.get("sort_order", 100)),
            fields.get("payload", ""),
            now,
            now,
        ),
    )
    return product_id


# Only these columns may be written through the admin panel. `kind` is absent on
# purpose: changing it on a sold product would change how past orders deliver.
EDITABLE = frozenset({
    "title_fa", "title_en", "description", "price_cents", "duration_days",
    "credits", "traffic_gb", "panel_id", "stock", "enabled", "sort_order", "payload",
})


def update_product(connection: sqlite3.Connection, product_id: str, column: str, value: Any) -> bool:
    if column not in EDITABLE:
        raise ValueError(f"{column} is not editable")
    cursor = connection.execute(
        f"UPDATE products SET {column}=?, updated_at=? WHERE id=?",
        (value, datetime.now(timezone.utc).isoformat(), product_id),
    )
    return cursor.rowcount > 0


def delete_product(connection: sqlite3.Connection, product_id: str) -> bool:
    """
    Removes a product from the catalogue.

    Past orders keep `product_id`, `product_kind` and `title` as plain columns
    rather than a foreign key, so deleting a product never rewrites sales history.
    """
    return connection.execute("DELETE FROM products WHERE id=?", (product_id,)).rowcount > 0


def payload_dict(row: sqlite3.Row) -> dict[str, Any]:
    """`payload` is free-form JSON; a malformed value must not crash a purchase."""
    raw = (row["payload"] or "").strip()
    if not raw:
        return {}
    try:
        parsed = json.loads(raw)
    except (ValueError, TypeError):
        return {"text": raw}
    return parsed if isinstance(parsed, dict) else {"text": raw}
