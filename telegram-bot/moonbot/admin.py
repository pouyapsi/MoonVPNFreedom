"""
Admin panel, entirely inside Telegram.

Every entry point re-checks `db.is_admin()` against the database. The role is
never trusted from a callback payload and never cached: revoking an admin has to
take effect on the next tap, not on the next restart.

Two accounts are protected from every destructive action:
  * the caller's own account — an admin who blocks themselves leaves no one, and
  * any id in MOONBOT_ADMIN_IDS — the bootstrap owner, restored at every startup.
"""
from __future__ import annotations

import logging
from datetime import timedelta
from typing import Any

from . import config, db, orders, panels, payments, products, strings, vault
from . import telegram as tg
from .telegram import esc

log = logging.getLogger("moonbot.admin")

USERS_PER_PAGE = 8


def guard(user_id: int) -> bool:
    return db.is_admin(user_id)


# ---------------------------------------------------------------- menu


def menu(chat_id: int, message_id: int | None = None) -> None:
    with db.db() as connection:
        users = int(connection.execute("SELECT COUNT(*) AS n FROM users").fetchone()["n"])
        blocked = int(connection.execute(
            "SELECT COUNT(*) AS n FROM users WHERE blocked_at IS NOT NULL"
        ).fetchone()["n"])
        total_orders = int(connection.execute("SELECT COUNT(*) AS n FROM orders").fetchone()["n"])
        review = int(connection.execute(
            "SELECT COUNT(*) AS n FROM orders WHERE status='awaiting_review'"
        ).fetchone()["n"])
        revenue = int(connection.execute(
            "SELECT COALESCE(SUM(price_cents), 0) AS n FROM orders WHERE status IN ('paid','delivered')"
        ).fetchone()["n"])
        active_products = int(connection.execute(
            "SELECT COUNT(*) AS n FROM products WHERE enabled=1"
        ).fetchone()["n"])

    body = strings.ADMIN_MENU.format(
        users=strings.fa_digits(users),
        blocked=strings.fa_digits(blocked),
        orders=strings.fa_digits(total_orders),
        review=strings.fa_digits(review),
        revenue=strings.money(revenue),
        products=strings.fa_digits(active_products),
    )
    keyboard = tg.inline([
        [(strings.ADMIN_BTN_PRODUCTS, "a:prod"), (strings.ADMIN_BTN_ORDERS, "a:rev")],
        [(strings.ADMIN_BTN_USERS, "a:users:0"), (strings.ADMIN_BTN_METHODS, "a:pm")],
        [(strings.ADMIN_BTN_PANELS, "a:pn")],
        [(strings.ADMIN_BTN_STATS, "a:stats"), (strings.ADMIN_BTN_BROADCAST, "a:bc")],
    ])
    if message_id:
        tg.edit(chat_id, message_id, body, keyboard=keyboard)
    else:
        tg.send(chat_id, body, keyboard=keyboard)


# ---------------------------------------------------------------- products


def product_list(chat_id: int, message_id: int) -> None:
    with db.db() as connection:
        rows = products.catalogue(connection, only_enabled=False)
    buttons = [
        [(
            f"{'✅' if row['enabled'] else '⛔'} {row['title_fa']} — {strings.money(row['price_cents'])}",
            f"a:p:{row['id']}",
        )]
        for row in rows
    ]
    buttons.append([(strings.ADMIN_BTN_ADD_PRODUCT, "a:new")])
    buttons.append([(strings.BTN_BACK, "a:menu")])
    tg.edit(chat_id, message_id, strings.ADMIN_PRODUCTS_TITLE, keyboard=tg.inline(buttons))


def product_detail(chat_id: int, message_id: int, product_id: str) -> None:
    with db.db() as connection:
        row = products.product_row(connection, product_id)
    if row is None:
        tg.edit(chat_id, message_id, strings.STALE_BUTTON, keyboard=tg.inline([[(strings.BTN_BACK, "a:prod")]]))
        return

    payload = (row["payload"] or "").strip()
    with db.db() as connection:
        panel = panels.panel_row(connection, row["panel_id"]) if row["panel_id"] else None
    body = strings.ADMIN_PRODUCT_DETAIL.format(
        title=esc(row["title_fa"]),
        id=esc(row["id"]),
        kind=strings.KIND_LABELS_FA.get(row["kind"], row["kind"]),
        price=strings.money(row["price_cents"]),
        days=strings.fa_digits(row["duration_days"]),
        traffic=(
            strings.TRAFFIC_UNLIMITED if not row["traffic_gb"]
            else strings.TRAFFIC_GB.format(gb=strings.fa_digits(row["traffic_gb"]))
        ),
        credits=strings.fa_digits(row["credits"]),
        panel=esc(panels.describe(panel)) if panel else strings.ADMIN_PANEL_AUTO,
        stock=strings.ADMIN_STOCK_UNLIMITED if row["stock"] < 0 else strings.fa_digits(row["stock"]),
        state=strings.ADMIN_STATE_ON if row["enabled"] else strings.ADMIN_STATE_OFF,
        payload=f"<code>{esc(payload[:200])}</code>" if payload else strings.ADMIN_PAYLOAD_EMPTY,
    )
    buttons = [
        [(strings.ADMIN_BTN_TOGGLE, f"a:tog:{row['id']}"), (strings.ADMIN_BTN_EDIT_PRICE, f"a:ep:{row['id']}")],
        [(strings.ADMIN_BTN_EDIT_TITLE, f"a:et:{row['id']}"), (strings.ADMIN_BTN_EDIT_DESC, f"a:ed:{row['id']}")],
        [(strings.ADMIN_BTN_EDIT_PAYLOAD, f"a:ey:{row['id']}"), (strings.ADMIN_BTN_EDIT_STOCK, f"a:es:{row['id']}")],
    ]
    if row["kind"] == "vpn":
        # Duration and traffic are what a panel needs, so they are only offered on
        # the kind that provisions one.
        buttons.append([
            (strings.ADMIN_BTN_EDIT_DAYS, f"a:ee:{row['id']}"),
            (strings.ADMIN_BTN_EDIT_TRAFFIC, f"a:eg:{row['id']}"),
        ])
        buttons.append([(strings.ADMIN_BTN_PICK_PANEL, f"a:pp:{row['id']}")])
    buttons.append([(strings.ADMIN_BTN_DELETE, f"a:del:{row['id']}")])
    buttons.append([(strings.BTN_BACK, "a:prod")])
    tg.edit(chat_id, message_id, body, keyboard=tg.inline(buttons))


def toggle_product(chat_id: int, message_id: int, product_id: str, callback_id: str) -> None:
    with db.db() as connection:
        row = products.product_row(connection, product_id)
        if row is None:
            tg.answer_callback(callback_id, strings.STALE_BUTTON, alert=True)
            return
        products.update_product(connection, product_id, "enabled", 0 if row["enabled"] else 1)
    tg.answer_callback(callback_id, strings.ADMIN_SAVED)
    product_detail(chat_id, message_id, product_id)


def confirm_delete(chat_id: int, message_id: int, product_id: str) -> None:
    tg.edit(chat_id, message_id, f"<b>{esc(product_id)}</b> حذف شود؟", keyboard=tg.inline([
        [(strings.ADMIN_BTN_CONFIRM_DELETE, f"a:delyes:{product_id}")],
        [(strings.BTN_BACK, f"a:p:{product_id}")],
    ]))


def do_delete(chat_id: int, message_id: int, product_id: str, callback_id: str) -> None:
    with db.db() as connection:
        products.delete_product(connection, product_id)
    tg.answer_callback(callback_id, strings.ADMIN_DELETED)
    product_list(chat_id, message_id)


def start_edit(chat_id: int, admin_id: int, product_id: str, field: str) -> None:
    prompts = {
        "price": strings.ADMIN_ASK_PRICE,
        "title": strings.ADMIN_ASK_TITLE,
        "desc": strings.ADMIN_ASK_DESC,
        "payload": strings.ADMIN_ASK_PAYLOAD,
        "stock": strings.ADMIN_ASK_STOCK,
        "days": strings.ADMIN_ASK_DAYS,
        "traffic": strings.ADMIN_ASK_TRAFFIC,
    }
    db.set_step(admin_id, f"edit_{field}", product_id)
    tg.send(chat_id, prompts[field])


def pick_panel(chat_id: int, message_id: int, product_id: str) -> None:
    """Chooses which panel a VPN plan is minted on."""
    with db.db() as connection:
        rows = panels.all_panels(connection)
    buttons = [[(strings.ADMIN_PANEL_ANY, f"a:sp:{product_id}:")]]
    for row in rows:
        mark = "" if row["enabled"] else "⛔ "
        buttons.append([(f"{mark}{panels.describe(row)}", f"a:sp:{product_id}:{row['id']}")])
    buttons.append([(strings.BTN_BACK, f"a:p:{product_id}")])
    tg.edit(chat_id, message_id, strings.ADMIN_PICK_PANEL, keyboard=tg.inline(buttons))


def set_panel(chat_id: int, message_id: int, product_id: str, panel_id: str, callback_id: str) -> None:
    with db.db() as connection:
        products.update_product(connection, product_id, "panel_id", panel_id)
    tg.answer_callback(callback_id, strings.ADMIN_SAVED)
    product_detail(chat_id, message_id, product_id)


def start_new_product(chat_id: int, message_id: int) -> None:
    buttons = [[(strings.KIND_LABELS_FA[kind], f"a:nk:{kind}")] for kind in products.KINDS]
    buttons.append([(strings.BTN_BACK, "a:prod")])
    tg.edit(chat_id, message_id, strings.ADMIN_NEW_PICK_KIND, keyboard=tg.inline(buttons))


def new_product_kind(chat_id: int, admin_id: int, kind: str) -> None:
    db.set_step(admin_id, "new_title", kind)
    tg.send(chat_id, strings.ADMIN_NEW_ASK_TITLE)


# ---------------------------------------------------------------- orders


def review_list(chat_id: int, message_id: int) -> None:
    with db.db() as connection:
        rows = connection.execute(
            "SELECT * FROM orders WHERE status='awaiting_review' ORDER BY created_at LIMIT 20"
        ).fetchall()
    if not rows:
        tg.edit(chat_id, message_id, strings.ADMIN_ORDERS_EMPTY,
                keyboard=tg.inline([[(strings.BTN_BACK, "a:menu")]]))
        return
    buttons = [
        [(f"{row['title']} — {strings.money(row['price_cents'])}", f"rev:{row['id']}")]
        for row in rows
    ]
    buttons.append([(strings.BTN_BACK, "a:menu")])
    tg.edit(chat_id, message_id, strings.ADMIN_BTN_ORDERS, keyboard=tg.inline(buttons))


def review_detail(chat_id: int, message_id: int | None, order_id: str) -> None:
    with db.db() as connection:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        if order is None:
            body, keyboard = strings.STALE_BUTTON, tg.inline([[(strings.BTN_BACK, "a:rev")]])
            tg.edit(chat_id, message_id, body, keyboard=keyboard) if message_id else tg.send(chat_id, body)
            return
        buyer = connection.execute(
            "SELECT username, email FROM users WHERE telegram_id=?", (order["telegram_id"],)
        ).fetchone()

    if order["status"] != "awaiting_review":
        body = f"{strings.ADMIN_ORDER_GONE}\n\nوضعیت: {strings.STATUS_LABELS.get(order['status'], order['status'])}"
        keyboard = tg.inline([[(strings.BTN_BACK, "a:rev")]])
    else:
        extra = ""
        if order["card_last4"]:
            extra += strings.ADMIN_ORDER_CARD.format(last4=esc(order["card_last4"]))
        if order["reference"]:
            extra += strings.ADMIN_ORDER_REFERENCE.format(reference=esc(order["reference"]))
        if buyer and buyer["email"]:
            extra += strings.ADMIN_ORDER_EMAIL.format(email=esc(buyer["email"]))
        handle = f"@{buyer['username']}" if buyer and buyer["username"] else "—"
        body = strings.ADMIN_ORDER_DETAIL.format(
            title=esc(order["title"]),
            price=strings.money(order["price_cents"]),
            method=strings.METHOD_LABELS.get(order["method_id"], order["method_id"]),
            buyer=f"{esc(handle)} (<code>{strings.fa_digits(order['telegram_id'])}</code>)",
            memo=esc(order["memo"]),
            extra=extra,
            date=strings.fa_digits(order["created_at"][:16].replace("T", " ")),
        )
        keyboard = tg.inline([
            [(strings.ADMIN_BTN_APPROVE, f"ok:{order['id']}"), (strings.ADMIN_BTN_REJECT, f"no:{order['id']}")],
            [(strings.BTN_BACK, "a:rev")],
        ])

    if message_id:
        tg.edit(chat_id, message_id, body, keyboard=keyboard)
    else:
        tg.send(chat_id, body, keyboard=keyboard)


def approve_order(chat_id: int, message_id: int, admin_id: int, order_id: str, callback_id: str) -> None:
    """Approves a manual payment, then delivers it in the same transaction."""
    with db.db() as connection:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        if order is None or order["status"] != "awaiting_review":
            tg.answer_callback(callback_id, strings.ADMIN_ORDER_GONE, alert=True)
            return
        orders.approve(connection, order_id, admin_id)
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        result = orders.deliver(connection, order)

    tg.answer_callback(callback_id, strings.ADMIN_APPROVED)
    tg.edit(chat_id, message_id, f"✅ {esc(order['title'])} — {strings.ADMIN_APPROVED}")
    try:
        tg.send(order["telegram_id"], f"{strings.PAID_OK}\n\n{result.message}")
    except tg.TelegramError as error:
        log.info("buyer notice failed for %s: %s", order_id, error)
    if result.needs_admin:
        # The approving admin is already here, so they get the reason inline rather
        # than as a separate broadcast to everyone.
        detail = f"\n\n<code>{esc(result.error[:300])}</code>" if result.error else ""
        tg.send(chat_id, f"⚠️ تحویل خودکار انجام نشد؛ باید دستی ارسال شود.{detail}")


def reject_order(chat_id: int, message_id: int, admin_id: int, order_id: str, callback_id: str) -> None:
    with db.db() as connection:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        if order is None or not orders.reject(connection, order_id, admin_id):
            tg.answer_callback(callback_id, strings.ADMIN_ORDER_GONE, alert=True)
            return
    tg.answer_callback(callback_id, strings.ADMIN_REJECTED)
    tg.edit(chat_id, message_id, f"❌ {esc(order['title'])} — {strings.ADMIN_REJECTED}")
    try:
        tg.send(order["telegram_id"], strings.BUYER_REJECTED.format(
            title=esc(order["title"]), memo=esc(order["memo"])
        ))
    except tg.TelegramError as error:
        log.info("buyer notice failed for %s: %s", order_id, error)


# ---------------------------------------------------------------- users


def user_list(chat_id: int, message_id: int, page: int) -> None:
    offset = max(0, page) * USERS_PER_PAGE
    with db.db() as connection:
        rows = connection.execute(
            """SELECT u.*, (SELECT COUNT(*) FROM orders o WHERE o.telegram_id=u.telegram_id) AS orders
               FROM users u ORDER BY u.last_seen_at DESC LIMIT ? OFFSET ?""",
            (USERS_PER_PAGE, offset),
        ).fetchall()
        total = int(connection.execute("SELECT COUNT(*) AS n FROM users").fetchone()["n"])

    lines = [strings.ADMIN_USERS_TITLE.format(page=strings.fa_digits(page + 1)), ""]
    buttons: list[list[tuple[str, str]]] = []
    for row in rows:
        name = f"@{row['username']}" if row["username"] else (row["first_name"] or "—")
        lines.append(strings.ADMIN_USER_LINE.format(
            icon="⛔" if row["blocked_at"] else ("🛠" if row["role"] == "admin" else "👤"),
            id=strings.fa_digits(row["telegram_id"]),
            name=esc(name),
            credits=strings.fa_digits(row["ai_credits"]),
            orders=strings.fa_digits(row["orders"]),
        ))
        buttons.append([(f"{name} — {row['telegram_id']}", f"a:u:{row['telegram_id']}")])

    nav: list[tuple[str, str]] = []
    if page > 0:
        nav.append(("◀️", f"a:users:{page - 1}"))
    if offset + USERS_PER_PAGE < total:
        nav.append(("▶️", f"a:users:{page + 1}"))
    if nav:
        buttons.append(nav)
    buttons.append([("🔍 جست‌وجو", "a:find"), (strings.BTN_BACK, "a:menu")])
    tg.edit(chat_id, message_id, "\n".join(lines), keyboard=tg.inline(buttons))


def user_detail(chat_id: int, message_id: int | None, target_id: int) -> None:
    with db.db() as connection:
        row = connection.execute("SELECT * FROM users WHERE telegram_id=?", (target_id,)).fetchone()
        if row is None:
            body = strings.ADMIN_USER_NOT_FOUND
            tg.edit(chat_id, message_id, body) if message_id else tg.send(chat_id, body)
            return
        count = int(connection.execute(
            "SELECT COUNT(*) AS n FROM orders WHERE telegram_id=?", (target_id,)
        ).fetchone()["n"])

    body = strings.ADMIN_USER_DETAIL.format(
        id=strings.fa_digits(row["telegram_id"]),
        username=f"@{esc(row['username'])}" if row["username"] else "—",
        role=row["role"],
        state=strings.ADMIN_USER_BLOCKED if row["blocked_at"] else strings.ADMIN_USER_ACTIVE,
        email=f"<code>{esc(row['email'])}</code>" if row["email"] else "—",
        credits=strings.fa_digits(row["ai_credits"]),
        orders=strings.fa_digits(count),
        created=strings.fa_digits(row["created_at"][:10]),
        seen=strings.fa_digits(row["last_seen_at"][:16].replace("T", " ")),
    )
    block_label = strings.ADMIN_BTN_UNBLOCK if row["blocked_at"] else strings.ADMIN_BTN_BLOCK
    role_label = strings.ADMIN_BTN_DEMOTE if row["role"] == "admin" else strings.ADMIN_BTN_PROMOTE
    keyboard = tg.inline([
        [(block_label, f"a:blk:{target_id}"), (role_label, f"a:role:{target_id}")],
        [(strings.ADMIN_BTN_ADD_CREDITS, f"a:cr:{target_id}"), (strings.ADMIN_BTN_MESSAGE_USER, f"a:msg:{target_id}")],
        [("🧾 سفارش‌ها", f"a:uo:{target_id}")],
        [(strings.BTN_BACK, "a:users:0")],
    ])
    if message_id:
        tg.edit(chat_id, message_id, body, keyboard=keyboard)
    else:
        tg.send(chat_id, body, keyboard=keyboard)


def _protected(admin_id: int, target_id: int) -> str:
    """Returns the refusal message, or '' when the action is allowed."""
    if admin_id == target_id:
        return strings.ADMIN_SELF_PROTECT
    if target_id in config.bootstrap_admin_ids():
        return strings.ADMIN_OWNER_PROTECT
    return ""


def toggle_block(chat_id: int, message_id: int, admin_id: int, target_id: int, callback_id: str) -> None:
    refusal = _protected(admin_id, target_id)
    if refusal:
        tg.answer_callback(callback_id, refusal, alert=True)
        return
    with db.db() as connection:
        row = connection.execute(
            "SELECT blocked_at FROM users WHERE telegram_id=?", (target_id,)
        ).fetchone()
        if row is None:
            tg.answer_callback(callback_id, strings.ADMIN_USER_NOT_FOUND, alert=True)
            return
        connection.execute(
            "UPDATE users SET blocked_at=? WHERE telegram_id=?",
            (None if row["blocked_at"] else db.iso(db.utc_now()), target_id),
        )
    tg.answer_callback(callback_id, strings.ADMIN_SAVED)
    user_detail(chat_id, message_id, target_id)


def toggle_role(chat_id: int, message_id: int, admin_id: int, target_id: int, callback_id: str) -> None:
    refusal = _protected(admin_id, target_id)
    if refusal:
        tg.answer_callback(callback_id, refusal, alert=True)
        return
    with db.db() as connection:
        row = connection.execute(
            "SELECT role FROM users WHERE telegram_id=?", (target_id,)
        ).fetchone()
        if row is None:
            tg.answer_callback(callback_id, strings.ADMIN_USER_NOT_FOUND, alert=True)
            return
        connection.execute(
            "UPDATE users SET role=? WHERE telegram_id=?",
            ("user" if row["role"] == "admin" else "admin", target_id),
        )
    tg.answer_callback(callback_id, strings.ADMIN_SAVED)
    user_detail(chat_id, message_id, target_id)


def user_orders(chat_id: int, message_id: int, target_id: int) -> None:
    with db.db() as connection:
        rows = connection.execute(
            "SELECT * FROM orders WHERE telegram_id=? ORDER BY created_at DESC LIMIT 15",
            (target_id,),
        ).fetchall()
    if not rows:
        tg.edit(chat_id, message_id, strings.ORDERS_EMPTY,
                keyboard=tg.inline([[(strings.BTN_BACK, f"a:u:{target_id}")]]))
        return
    lines = [f"<b>سفارش‌های</b> <code>{strings.fa_digits(target_id)}</code>", ""]
    for row in rows:
        lines.append(strings.ORDER_LINE.format(
            icon=strings.STATUS_ICONS.get(row["status"], "•"),
            title=esc(row["title"]),
            price=strings.money(row["price_cents"]),
            status=strings.STATUS_LABELS.get(row["status"], row["status"]),
            memo=esc(row["memo"]),
            date=strings.fa_digits(row["created_at"][:10]),
        ))
        lines.append("")
    tg.edit(chat_id, message_id, "\n".join(lines).strip(),
            keyboard=tg.inline([[(strings.BTN_BACK, f"a:u:{target_id}")]]))


# ---------------------------------------------------------------- payment methods


def method_list(chat_id: int, message_id: int) -> None:
    with db.db() as connection:
        rows = payments.all_methods(connection)
    buttons = []
    for row in rows:
        icon = "✅" if payments.usable(row) else ("⚠️" if row["enabled"] else "⛔")
        buttons.append([(
            f"{icon} {strings.METHOD_LABELS.get(row['id'], row['id'])}", f"a:m:{row['id']}"
        )])
    buttons.append([(strings.BTN_BACK, "a:menu")])
    tg.edit(chat_id, message_id, strings.ADMIN_METHODS_TITLE, keyboard=tg.inline(buttons))


def method_detail(chat_id: int, message_id: int, method_id: str) -> None:
    with db.db() as connection:
        row = payments.method_row(connection, method_id)
    if row is None:
        tg.edit(chat_id, message_id, strings.STALE_BUTTON, keyboard=tg.inline([[(strings.BTN_BACK, "a:pm")]]))
        return

    kinds = {
        "onchain": strings.ADMIN_METHOD_AUTO if payments.is_auto_settled(row["id"]) else strings.ADMIN_METHOD_MANUAL,
        "manual": strings.ADMIN_METHOD_MANUAL,
        "stars": strings.ADMIN_METHOD_STARS,
    }
    body = strings.ADMIN_METHOD_DETAIL.format(
        label=strings.METHOD_LABELS.get(row["id"], row["id"]),
        id=esc(row["id"]),
        kind=kinds.get(row["kind"], row["kind"]),
        network=esc(row["network"] or "—"),
        address=f"<code>{esc(row['address'])}</code>" if row["address"] else strings.ADMIN_METHOD_NO_ADDRESS,
        state=strings.ADMIN_STATE_ON if row["enabled"] else strings.ADMIN_STATE_OFF,
        instructions=esc(row["instructions"] or "—"),
    )
    tg.edit(chat_id, message_id, body, keyboard=tg.inline([
        [(strings.ADMIN_BTN_TOGGLE, f"a:mt:{row['id']}")],
        [(strings.ADMIN_BTN_EDIT_ADDRESS, f"a:ma:{row['id']}")],
        [(strings.ADMIN_BTN_EDIT_INSTRUCTIONS, f"a:mi:{row['id']}")],
        [(strings.BTN_BACK, "a:pm")],
    ]))


def toggle_method(chat_id: int, message_id: int, method_id: str, callback_id: str) -> None:
    with db.db() as connection:
        row = payments.method_row(connection, method_id)
        if row is None:
            tg.answer_callback(callback_id, strings.STALE_BUTTON, alert=True)
            return
        # Enabling a method with no address would offer the buyer an order they
        # cannot pay, so the refusal happens here rather than at order time.
        if not row["enabled"] and row["kind"] != "stars" and not (row["address"] or "").strip():
            tg.answer_callback(callback_id, strings.ADMIN_METHOD_NEEDS_ADDRESS, alert=True)
            return
        connection.execute(
            "UPDATE payment_methods SET enabled=?, updated_at=? WHERE id=?",
            (0 if row["enabled"] else 1, db.iso(db.utc_now()), method_id),
        )
    tg.answer_callback(callback_id, strings.ADMIN_SAVED)
    method_detail(chat_id, message_id, method_id)


def start_method_edit(chat_id: int, admin_id: int, method_id: str, field: str) -> None:
    db.set_step(admin_id, f"method_{field}", method_id)
    tg.send(chat_id, strings.ADMIN_ASK_ADDRESS if field == "address" else strings.ADMIN_ASK_INSTRUCTIONS)


# ---------------------------------------------------------------- panels


def panel_list(chat_id: int, message_id: int) -> None:
    with db.db() as connection:
        rows = panels.all_panels(connection)
    buttons: list[list[tuple[str, str]]] = []
    for row in rows:
        if not row["enabled"]:
            icon = "⛔"
        elif row["last_error"]:
            icon = "⚠️"
        elif row["last_ok_at"]:
            icon = "✅"
        else:
            # Registered but never reached: not an error yet, not proven either.
            icon = "•"
        buttons.append([(f"{icon} {panels.describe(row)}", f"a:pnl:{row['id']}")])
    buttons.append([(strings.ADMIN_BTN_ADD_PANEL, "a:pnew")])
    buttons.append([(strings.BTN_BACK, "a:menu")])
    title = strings.ADMIN_PANELS_TITLE if rows else strings.ADMIN_PANELS_EMPTY
    tg.edit(chat_id, message_id, title, keyboard=tg.inline(buttons))


def panel_detail(chat_id: int, message_id: int, panel_id: str) -> None:
    with db.db() as connection:
        row = panels.panel_row(connection, panel_id)
    if row is None:
        tg.edit(chat_id, message_id, strings.STALE_BUTTON,
                keyboard=tg.inline([[(strings.BTN_BACK, "a:pn")]]))
        return

    body = strings.ADMIN_PANEL_DETAIL.format(
        label=esc(row["label"] or panels.KIND_LABELS.get(row["kind"], row["kind"])),
        id=esc(row["id"]),
        kind=panels.KIND_LABELS.get(row["kind"], row["kind"]),
        base_url=esc(row["base_url"]),
        username=esc(row["username"]),
        tls=strings.ADMIN_PANEL_TLS_ON if row["verify_tls"] else strings.ADMIN_PANEL_TLS_OFF,
        state=strings.ADMIN_STATE_ON if row["enabled"] else strings.ADMIN_STATE_OFF,
        last_ok=(
            strings.fa_digits(row["last_ok_at"][:16].replace("T", " "))
            if row["last_ok_at"] else strings.ADMIN_PANEL_NEVER
        ),
        error=(
            strings.ADMIN_PANEL_ERROR_LINE.format(error=esc(row["last_error"]))
            if row["last_error"] else ""
        ),
    )
    tg.edit(chat_id, message_id, body, keyboard=tg.inline([
        [(strings.ADMIN_BTN_TEST_PANEL, f"a:pt:{row['id']}")],
        [(strings.ADMIN_BTN_TOGGLE, f"a:pg:{row['id']}"), (strings.ADMIN_BTN_PANEL_TLS, f"a:ps:{row['id']}")],
        [(strings.ADMIN_BTN_PANEL_PASSWORD, f"a:pw:{row['id']}")],
        [(strings.ADMIN_BTN_DELETE, f"a:pd:{row['id']}")],
        [(strings.BTN_BACK, "a:pn")],
    ]))


def test_panel(chat_id: int, message_id: int, panel_id: str, callback_id: str) -> None:
    """Signs in and reports what the panel offers. Creates nothing."""
    tg.answer_callback(callback_id, strings.ADMIN_PANEL_TESTING)
    with db.db() as connection:
        row = panels.panel_row(connection, panel_id)
    if row is None:
        tg.send(chat_id, strings.STALE_BUTTON)
        return
    try:
        summary = panels.test_connection(row)
    except panels.PanelError as error:
        with db.db() as connection:
            panels.record_result(connection, panel_id, str(error))
        tg.send(chat_id, strings.ADMIN_PANEL_TEST_FAILED.format(error=esc(str(error))))
        panel_detail(chat_id, message_id, panel_id)
        return
    with db.db() as connection:
        panels.record_result(connection, panel_id)
    tg.send(chat_id, strings.ADMIN_PANEL_TEST_OK.format(result=esc(summary)))
    panel_detail(chat_id, message_id, panel_id)


def toggle_panel(chat_id: int, message_id: int, panel_id: str, callback_id: str) -> None:
    with db.db() as connection:
        row = panels.panel_row(connection, panel_id)
        if row is None:
            tg.answer_callback(callback_id, strings.STALE_BUTTON, alert=True)
            return
        connection.execute(
            "UPDATE panels SET enabled=?, updated_at=? WHERE id=?",
            (0 if row["enabled"] else 1, db.iso(db.utc_now()), panel_id),
        )
    tg.answer_callback(callback_id, strings.ADMIN_SAVED)
    panel_detail(chat_id, message_id, panel_id)


def toggle_panel_tls(chat_id: int, message_id: int, panel_id: str, callback_id: str) -> None:
    with db.db() as connection:
        row = panels.panel_row(connection, panel_id)
        if row is None:
            tg.answer_callback(callback_id, strings.STALE_BUTTON, alert=True)
            return
        connection.execute(
            "UPDATE panels SET verify_tls=?, updated_at=? WHERE id=?",
            (0 if row["verify_tls"] else 1, db.iso(db.utc_now()), panel_id),
        )
    tg.answer_callback(callback_id, strings.ADMIN_SAVED)
    panel_detail(chat_id, message_id, panel_id)


def confirm_delete_panel(chat_id: int, message_id: int, panel_id: str) -> None:
    with db.db() as connection:
        row = panels.panel_row(connection, panel_id)
    if row is None:
        tg.edit(chat_id, message_id, strings.STALE_BUTTON,
                keyboard=tg.inline([[(strings.BTN_BACK, "a:pn")]]))
        return
    tg.edit(
        chat_id, message_id,
        strings.ADMIN_PANEL_CONFIRM_DELETE.format(label=esc(panels.describe(row))),
        keyboard=tg.inline([
            [(strings.ADMIN_BTN_CONFIRM_DELETE, f"a:pdy:{panel_id}")],
            [(strings.BTN_BACK, f"a:pnl:{panel_id}")],
        ]),
    )


def do_delete_panel(chat_id: int, message_id: int, panel_id: str, callback_id: str) -> None:
    with db.db() as connection:
        connection.execute("DELETE FROM panels WHERE id=?", (panel_id,))
        # A product pointing at it falls back to "first enabled panel" rather than
        # keeping a dangling id that resolve_panel would have to skip on every order.
        connection.execute("UPDATE products SET panel_id='' WHERE panel_id=?", (panel_id,))
    tg.answer_callback(callback_id, strings.ADMIN_PANEL_DELETED)
    panel_list(chat_id, message_id)


def start_new_panel(chat_id: int, message_id: int) -> None:
    if not vault.configured():
        # Refused before the wizard, not after the password is typed: asking for a
        # secret the bot cannot store would be the worst possible order.
        tg.edit(chat_id, message_id, strings.ADMIN_PANEL_NO_KEY,
                keyboard=tg.inline([[(strings.BTN_BACK, "a:pn")]]))
        return
    buttons = [[(panels.KIND_LABELS[kind], f"a:pk:{kind}")] for kind in panels.KINDS]
    buttons.append([(strings.BTN_BACK, "a:pn")])
    tg.edit(chat_id, message_id, strings.ADMIN_PANEL_NEW_PICK_KIND, keyboard=tg.inline(buttons))


def new_panel_kind(chat_id: int, admin_id: int, kind: str) -> None:
    if kind not in panels.KINDS:
        tg.send(chat_id, strings.STALE_BUTTON)
        return
    db.set_step(admin_id, "panel_url", kind)
    tg.send(chat_id, strings.ADMIN_PANEL_ASK_URL)


def start_panel_password(chat_id: int, admin_id: int, panel_id: str) -> None:
    db.set_step(admin_id, "panel_repass", panel_id)
    tg.send(chat_id, strings.ADMIN_PANEL_ASK_PASSWORD)


# ---------------------------------------------------------------- stats


def stats(chat_id: int, message_id: int) -> None:
    week_ago = db.iso(db.utc_now() - timedelta(days=7))
    month_ago = db.iso(db.utc_now() - timedelta(days=30))
    with db.db() as connection:
        def scalar(sql: str, params: tuple[Any, ...] = ()) -> int:
            return int(connection.execute(sql, params).fetchone()[0])

        body = strings.ADMIN_STATS.format(
            users=strings.fa_digits(scalar("SELECT COUNT(*) FROM users")),
            active=strings.fa_digits(scalar("SELECT COUNT(*) FROM users WHERE last_seen_at >= ?", (week_ago,))),
            blocked=strings.fa_digits(scalar("SELECT COUNT(*) FROM users WHERE blocked_at IS NOT NULL")),
            orders=strings.fa_digits(scalar("SELECT COUNT(*) FROM orders")),
            delivered=strings.fa_digits(scalar("SELECT COUNT(*) FROM orders WHERE status='delivered'")),
            review=strings.fa_digits(scalar("SELECT COUNT(*) FROM orders WHERE status='awaiting_review'")),
            pending=strings.fa_digits(scalar("SELECT COUNT(*) FROM orders WHERE status='pending'")),
            revenue=strings.money(scalar(
                "SELECT COALESCE(SUM(price_cents),0) FROM orders WHERE status IN ('paid','delivered')"
            )),
            revenue30=strings.money(scalar(
                "SELECT COALESCE(SUM(price_cents),0) FROM orders WHERE status IN ('paid','delivered') AND created_at >= ?",
                (month_ago,),
            )),
            credits=strings.fa_digits(scalar(
                "SELECT COALESCE(SUM(credits),0) FROM products p JOIN orders o ON o.product_id=p.id "
                "WHERE o.status='delivered' AND p.kind='ai'"
            )),
            tokens=strings.fa_digits(scalar(
                "SELECT COALESCE(SUM(input_tokens+output_tokens),0) FROM ai_usage"
            )),
        )
    tg.edit(chat_id, message_id, body, keyboard=tg.inline([[(strings.BTN_BACK, "a:menu")]]))


# ---------------------------------------------------------------- text steps


def handle_step(
    chat_id: int,
    admin_id: int,
    step: str,
    context: str,
    text: str,
    message_id: int | None = None,
) -> bool:
    """
    Consumes an admin's typed answer. Returns True when the step was handled.

    `main` calls this before the buyer's handler for an administrator, so an admin
    editing a price does not have the message read as a card number.

    `message_id` is the admin's own message, so a step that collects a secret can
    delete it from the chat afterwards.
    """
    value = text.strip()
    numeric = orders.normalize_digits(value)

    # ---- product edits ----
    if step == "edit_price":
        cents = _parse_price(numeric)
        if cents is None:
            tg.send(chat_id, strings.ADMIN_BAD_NUMBER)
            return True
        with db.db() as connection:
            products.update_product(connection, context, "price_cents", cents)
        db.clear_step(admin_id)
        tg.send(chat_id, strings.ADMIN_SAVED)
        return True

    if step in {"edit_title", "edit_desc", "edit_payload"}:
        column = {"edit_title": "title_fa", "edit_desc": "description", "edit_payload": "payload"}[step]
        stored = "" if value == "-" else value
        with db.db() as connection:
            products.update_product(connection, context, column, stored)
        db.clear_step(admin_id)
        tg.send(chat_id, strings.ADMIN_SAVED)
        return True

    if step in {"edit_stock", "edit_days", "edit_traffic"}:
        try:
            amount = int(numeric)
        except ValueError:
            tg.send(chat_id, strings.ADMIN_BAD_NUMBER)
            return True
        # Stock alone accepts -1 as "unlimited"; a negative duration or traffic is a
        # typo, and 0 traffic already means unlimited on all three panels.
        column, floor = {
            "edit_stock": ("stock", -1),
            "edit_days": ("duration_days", 0),
            "edit_traffic": ("traffic_gb", 0),
        }[step]
        with db.db() as connection:
            products.update_product(connection, context, column, max(floor, amount))
        db.clear_step(admin_id)
        tg.send(chat_id, strings.ADMIN_SAVED)
        return True

    # ---- new product wizard ----
    if step.startswith("new_"):
        return _new_product_step(chat_id, admin_id, step, context, value, numeric)

    # ---- panels ----
    if step.startswith("panel_"):
        return _panel_step(chat_id, admin_id, step, context, value, message_id)

    # ---- payment methods ----
    if step in {"method_address", "method_instructions"}:
        column = "address" if step == "method_address" else "instructions"
        with db.db() as connection:
            connection.execute(
                f"UPDATE payment_methods SET {column}=?, updated_at=? WHERE id=?",
                ("" if value == "-" else value, db.iso(db.utc_now()), context),
            )
        db.clear_step(admin_id)
        tg.send(chat_id, strings.ADMIN_SAVED)
        return True

    # ---- users ----
    if step == "find_user":
        _find_user(chat_id, value, numeric)
        db.clear_step(admin_id)
        return True

    if step == "add_credits":
        try:
            amount = int(numeric)
        except ValueError:
            tg.send(chat_id, strings.ADMIN_BAD_NUMBER)
            return True
        with db.db() as connection:
            connection.execute(
                "UPDATE users SET ai_credits=MAX(0, ai_credits+?) WHERE telegram_id=?",
                (amount, int(context)),
            )
        db.clear_step(admin_id)
        tg.send(chat_id, strings.ADMIN_SAVED)
        user_detail(chat_id, None, int(context))
        return True

    if step == "message_user":
        db.clear_step(admin_id)
        try:
            tg.send(int(context), esc(value))
        except tg.TelegramError:
            tg.send(chat_id, strings.ADMIN_MESSAGE_FAILED)
            return True
        tg.send(chat_id, strings.ADMIN_MESSAGE_SENT)
        return True

    # ---- broadcast ----
    if step == "broadcast":
        db.set_step(admin_id, "broadcast_confirm", value)
        with db.db() as connection:
            count = int(connection.execute(
                "SELECT COUNT(*) AS n FROM users WHERE blocked_at IS NULL"
            ).fetchone()["n"])
        tg.send(
            chat_id,
            f"{esc(value)}\n\n{strings.ADMIN_BROADCAST_CONFIRM.format(count=strings.fa_digits(count))}",
            keyboard=tg.inline([
                [(strings.ADMIN_BTN_BROADCAST_SEND, "a:bcgo")],
                [(strings.BTN_CANCEL, "a:menu")],
            ]),
        )
        return True

    return False


def _parse_price(value: str) -> int | None:
    try:
        amount = float(value.replace(",", "").replace("٫", "."))
    except ValueError:
        return None
    if not 0 < amount <= 100_000:
        return None
    return round(amount * 100)


def _new_product_step(chat_id: int, admin_id: int, step: str, context: str, value: str, numeric: str) -> bool:
    """
    The add-product wizard. `context` accumulates as `kind|title|title_en|price|…`,
    which keeps the whole draft in one row and survives a restart.
    """
    parts = context.split("|")
    kind = parts[0]

    if step == "new_title":
        db.set_step(admin_id, "new_title_en", f"{kind}|{value}")
        tg.send(chat_id, strings.ADMIN_NEW_ASK_TITLE_EN)
        return True

    if step == "new_title_en":
        title_en = "" if value == "-" else value
        db.set_step(admin_id, "new_price", f"{context}|{title_en}")
        tg.send(chat_id, strings.ADMIN_NEW_ASK_PRICE)
        return True

    if step == "new_price":
        cents = _parse_price(numeric)
        if cents is None:
            tg.send(chat_id, strings.ADMIN_BAD_NUMBER)
            return True
        next_step = "new_credits" if kind == "ai" else "new_days"
        prompt = strings.ADMIN_NEW_ASK_CREDITS if kind == "ai" else strings.ADMIN_NEW_ASK_DAYS
        db.set_step(admin_id, next_step, f"{context}|{cents}")
        tg.send(chat_id, prompt)
        return True

    if step in {"new_days", "new_credits"}:
        try:
            amount = max(0, int(numeric))
        except ValueError:
            tg.send(chat_id, strings.ADMIN_BAD_NUMBER)
            return True
        if step == "new_days" and kind == "vpn":
            # A VPN plan needs both numbers the panel is given, so traffic is asked
            # here rather than left at the 0 that would mean unlimited.
            db.set_step(admin_id, "new_traffic", f"{context}|{amount}")
            tg.send(chat_id, strings.ADMIN_ASK_TRAFFIC)
            return True
        db.set_step(admin_id, "new_desc", f"{context}|{amount}|0")
        tg.send(chat_id, strings.ADMIN_NEW_ASK_DESC)
        return True

    if step == "new_traffic":
        try:
            traffic = max(0, int(numeric))
        except ValueError:
            tg.send(chat_id, strings.ADMIN_BAD_NUMBER)
            return True
        db.set_step(admin_id, "new_desc", f"{context}|{traffic}")
        tg.send(chat_id, strings.ADMIN_NEW_ASK_DESC)
        return True

    if step == "new_desc":
        description = "" if value == "-" else value
        kind, title_fa, title_en, price, amount, traffic = (parts + ["", "", "", "0", "0", "0"])[:6]
        fields = {
            "kind": kind,
            "title_fa": title_fa,
            "title_en": title_en,
            "description": description,
            "price_cents": int(price),
            "duration_days": 0 if kind == "ai" else int(amount),
            "credits": int(amount) if kind == "ai" else 0,
            "traffic_gb": int(traffic) if kind == "vpn" else 0,
        }
        with db.db() as connection:
            product_id = products.create_product(connection, fields)
        db.clear_step(admin_id)
        tg.send(chat_id, strings.ADMIN_NEW_DONE.format(id=esc(product_id)))
        return True

    return False


def _panel_step(
    chat_id: int,
    admin_id: int,
    step: str,
    context: str,
    value: str,
    message_id: int | None,
) -> bool:
    """
    The add-panel wizard: kind → address → username → password → connection test.

    `context` accumulates as `kind|base_url|username`. The password is never put in
    the context, so a half-finished wizard leaves no secret in `chat_state`; it is
    sealed and written straight to the panels table.
    """
    parts = context.split("|")

    if step == "panel_url":
        url = value.strip().rstrip("/")
        if not url.startswith(("http://", "https://")):
            tg.send(chat_id, strings.ADMIN_PANEL_BAD_URL)
            return True
        db.set_step(admin_id, "panel_user", f"{parts[0]}|{url}")
        tg.send(chat_id, strings.ADMIN_PANEL_ASK_USERNAME)
        return True

    if step == "panel_user":
        db.set_step(admin_id, "panel_pass", f"{context}|{value}")
        tg.send(chat_id, strings.ADMIN_PANEL_ASK_PASSWORD)
        return True

    if step == "panel_pass":
        db.clear_step(admin_id)
        _forget_secret(chat_id, message_id)
        kind, base_url, username = (parts + ["", "", ""])[:3]
        try:
            with db.db() as connection:
                panel_id = panels.register(
                    connection, kind=kind, base_url=base_url,
                    username=username, password=value,
                )
        except (panels.PanelError, vault.VaultNotConfigured) as error:
            tg.send(chat_id, strings.ADMIN_PANEL_TEST_FAILED.format(error=esc(str(error))))
            return True
        _verify_new_panel(chat_id, panel_id)
        return True

    if step == "panel_repass":
        db.clear_step(admin_id)
        _forget_secret(chat_id, message_id)
        try:
            sealed = vault.seal(value)
        except vault.VaultNotConfigured as error:
            tg.send(chat_id, strings.ADMIN_PANEL_TEST_FAILED.format(error=esc(str(error))))
            return True
        with db.db() as connection:
            connection.execute(
                "UPDATE panels SET password_sealed=?, last_error='', updated_at=? WHERE id=?",
                (sealed, db.iso(db.utc_now()), context),
            )
        # A cached token was minted with the old password, so it has to go.
        panels.forget_token(context)
        tg.send(chat_id, strings.ADMIN_PANEL_PASSWORD_SAVED)
        _verify_new_panel(chat_id, context)
        return True

    return False


def _forget_secret(chat_id: int, message_id: int | None) -> None:
    """
    Removes the admin's own message containing a panel password.

    Telegram keeps chat history on its servers and on every device the admin is
    signed into, so a password typed into the chat outlives the wizard unless it is
    deleted. Best effort: an old message can no longer be deleted, and that is not
    a reason to fail the step.
    """
    if message_id is None:
        return
    try:
        tg.delete_message(chat_id, message_id)
    except tg.TelegramError as error:
        log.info("could not delete the password message: %s", error)


def _verify_new_panel(chat_id: int, panel_id: str) -> None:
    """Tests a freshly stored panel and reports what happened, in one message."""
    with db.db() as connection:
        row = panels.panel_row(connection, panel_id)
    if row is None:
        return
    try:
        summary = panels.test_connection(row)
    except panels.PanelError as error:
        with db.db() as connection:
            panels.record_result(connection, panel_id, str(error))
        tg.send(chat_id, strings.ADMIN_PANEL_ADDED_UNTESTED.format(
            id=esc(panel_id), error=esc(str(error))
        ))
        return
    with db.db() as connection:
        panels.record_result(connection, panel_id)
    tg.send(chat_id, strings.ADMIN_PANEL_ADDED.format(id=esc(panel_id), result=esc(summary)))


def _find_user(chat_id: int, value: str, numeric: str) -> None:
    handle = value.lstrip("@").lower()
    with db.db() as connection:
        if numeric.isdigit():
            row = connection.execute(
                "SELECT telegram_id FROM users WHERE telegram_id=?", (int(numeric),)
            ).fetchone()
        else:
            row = connection.execute(
                "SELECT telegram_id FROM users WHERE LOWER(username)=?", (handle,)
            ).fetchone()
    if row is None:
        tg.send(chat_id, strings.ADMIN_USER_NOT_FOUND)
        return
    user_detail(chat_id, None, int(row["telegram_id"]))


# ---------------------------------------------------------------- broadcast


def run_broadcast(chat_id: int, admin_id: int, text: str) -> None:
    with db.db() as connection:
        rows = connection.execute(
            "SELECT telegram_id FROM users WHERE blocked_at IS NULL"
        ).fetchall()
    sent = failed = 0
    for row in rows:
        try:
            tg.send(int(row["telegram_id"]), esc(text))
            sent += 1
        except tg.TelegramError:
            # A user who blocked the bot is the normal case here, not an incident.
            failed += 1
    db.clear_step(admin_id)
    tg.send(chat_id, strings.ADMIN_BROADCAST_DONE.format(
        sent=strings.fa_digits(sent), failed=strings.fa_digits(failed)
    ))
