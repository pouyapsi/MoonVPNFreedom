"""
Buyer-facing handlers.

One function per interaction, dispatched from `main.py`. Admin flows live in
`admin.py`; the split is by audience, not by feature, because every admin path
needs the same `is_admin` guard and it is easier to audit in one file.

Two conventions hold throughout:
  * `callback_data` is `verb:arg` and never carries anything longer than an id —
    Telegram caps it at 64 bytes.
  * Anything a user typed is passed through `telegram.esc()` before it reaches a
    template, so an angle bracket in a note cannot break the HTML parse.
"""
from __future__ import annotations

import logging
import sqlite3
from typing import Any

from . import ai, chain, config, db, moongate, orders, payments, products, strings
from . import telegram as tg
from .telegram import esc

log = logging.getLogger("moonbot.handlers")


# ---------------------------------------------------------------- keyboards


def main_menu(telegram_id: int) -> dict[str, Any]:
    rows = [
        [strings.MENU_SHOP, strings.MENU_ACCOUNT],
        [strings.MENU_AI, strings.MENU_HELP],
    ]
    if db.is_admin(telegram_id):
        rows.append([strings.MENU_ADMIN])
    return tg.reply_keyboard(rows)


def support_suffix() -> str:
    contact = config.support_contact()
    return strings.SUPPORT_LINE.format(contact=esc(contact)) if contact else ""


# ---------------------------------------------------------------- entry points


def start(chat_id: int, user: sqlite3.Row) -> None:
    tg.send(chat_id, strings.START, keyboard=main_menu(user["telegram_id"]))


def help_text(chat_id: int) -> None:
    tg.send(chat_id, strings.HELP + support_suffix())


# ---------------------------------------------------------------- shop


def shop(chat_id: int, message_id: int | None = None) -> None:
    with db.db() as connection:
        kinds = products.kinds_available(connection)
    if not kinds:
        tg.send(chat_id, strings.SHOP_EMPTY)
        return
    rows = [[(strings.KIND_LABELS_FA[kind], f"kind:{kind}")] for kind in kinds]
    keyboard = tg.inline(rows)
    if message_id:
        tg.edit(chat_id, message_id, strings.SHOP_PICK_KIND, keyboard=keyboard)
    else:
        tg.send(chat_id, strings.SHOP_PICK_KIND, keyboard=keyboard)


def show_kind(chat_id: int, message_id: int, kind: str) -> None:
    with db.db() as connection:
        rows = products.catalogue(connection, kind=kind)
    if not rows:
        tg.edit(chat_id, message_id, strings.SHOP_EMPTY, keyboard=tg.inline([[(strings.BTN_BACK, "shop")]]))
        return
    buttons = [
        [(f"{row['title_fa']} — {strings.money(row['price_cents'])}", f"item:{row['id']}")]
        for row in rows
    ]
    buttons.append([(strings.BTN_BACK, "shop")])
    tg.edit(
        chat_id,
        message_id,
        strings.SHOP_PICK_PRODUCT.format(kind=strings.KIND_LABELS_FA.get(kind, kind)),
        keyboard=tg.inline(buttons),
    )


def show_product(chat_id: int, message_id: int, product_id: str) -> None:
    with db.db() as connection:
        row = products.product_row(connection, product_id)
        methods = payments.buyer_methods(connection)
    if row is None or not row["enabled"]:
        tg.edit(chat_id, message_id, strings.STALE_BUTTON, keyboard=tg.inline([[(strings.BTN_BACK, "shop")]]))
        return

    body = strings.PRODUCT_DETAIL.format(
        title=esc(row["title_fa"]),
        description=esc(row["description"]),
        price=strings.money(row["price_cents"]),
        duration=(
            strings.PRODUCT_DURATION.format(days=strings.fa_digits(row["duration_days"]))
            if row["duration_days"] else ""
        ),
        credits=(
            strings.PRODUCT_CREDITS.format(credits=strings.fa_digits(row["credits"]))
            if row["credits"] else ""
        ),
    )
    if not methods:
        tg.edit(chat_id, message_id, f"{body}\n\n{strings.NO_METHODS}",
                keyboard=tg.inline([[(strings.BTN_BACK, f"kind:{row['kind']}")]]))
        return

    buttons = [
        [(strings.METHOD_LABELS.get(method["id"], method["id"]), f"pay:{row['id']}:{method['id']}")]
        for method in methods
    ]
    buttons.append([(strings.BTN_BACK, f"kind:{row['kind']}")])
    tg.edit(chat_id, message_id, body, keyboard=tg.inline(buttons))


# ---------------------------------------------------------------- ordering


def begin_order(chat_id: int, message_id: int, user_id: int, product_id: str, method_id: str) -> None:
    """
    Creates the order, or asks for the MoonGate email first.

    The email is collected *before* the order exists: a paid MoonGate order with
    nowhere to deliver would need a refund, and asking first costs one message.
    """
    with db.db() as connection:
        product = products.product_row(connection, product_id)
        method = payments.method_row(connection, method_id)
        if product is None or method is None:
            tg.edit(chat_id, message_id, strings.STALE_BUTTON)
            return
        if product["kind"] == "moongate":
            account = connection.execute(
                "SELECT email FROM users WHERE telegram_id=?", (user_id,)
            ).fetchone()
            if not (account and (account["email"] or "").strip()):
                db.set_step(user_id, "await_email", f"{product_id}|{method_id}")
                tg.edit(chat_id, message_id, strings.ASK_MOONGATE_EMAIL)
                return
        try:
            order = orders.create(connection, user_id, product, method)
        except orders.OrderError as error:
            tg.edit(chat_id, message_id, str(error), keyboard=tg.inline([[(strings.BTN_BACK, "shop")]]))
            return

    _present_order(chat_id, order, method, message_id=message_id)


def _present_order(
    chat_id: int,
    order: sqlite3.Row,
    method: sqlite3.Row,
    *,
    message_id: int | None = None,
) -> None:
    kind = method["kind"]
    if kind == "stars":
        # Telegram owns this flow: the invoice is its own message and the buttons
        # come from Telegram, so no keyboard of ours is attached.
        tg.send_stars_invoice(
            chat_id,
            order["title"][:32],
            f"{order['title']} — {strings.money(order['price_cents'])}",
            f"order:{order['id']}",
            orders.stars_price(order["price_cents"]),
        )
        return

    if kind == "onchain":
        minutes = max(1, int((db.parse(order["expires_at"]) - db.utc_now()).total_seconds() // 60))
        body = strings.ORDER_ONCHAIN.format(
            title=esc(order["title"]),
            amount=strings.ton_amount(order["amount_nano"]),
            ticker=chain.ticker(order["method_id"]),
            price=strings.money(order["price_cents"]),
            address=esc(method["address"]),
            memo=esc(order["memo"]),
            minutes=strings.fa_digits(minutes),
        )
        if not payments.is_auto_settled(order["method_id"]):
            body += strings.ORDER_ONCHAIN_MANUAL_NOTE
        label = strings.BTN_CHECK if payments.is_auto_settled(order["method_id"]) else strings.BTN_PAID
        keyboard = tg.inline([
            [(label, f"paid:{order['id']}")],
            [(strings.BTN_CANCEL, f"kill:{order['id']}")],
        ])
    else:
        instructions = (method["instructions"] or "").strip()
        lines = [strings.PAY_ADDRESS_LINE.format(address=esc(method["address"]))]
        if instructions:
            lines.append(esc(instructions))
        lines.append(
            strings.ORDER_MANUAL_GENERIC if method["id"] != "card-to-card" else ""
        )
        body = strings.ORDER_MANUAL.format(
            title=esc(order["title"]),
            price=strings.money(order["price_cents"]),
            instructions="\n\n".join(part for part in lines if part),
            memo=esc(order["memo"]),
        )
        keyboard = tg.inline([
            [(strings.BTN_PAID, f"paid:{order['id']}")],
            [(strings.BTN_CANCEL, f"kill:{order['id']}")],
        ])

    if message_id:
        tg.edit(chat_id, message_id, body, keyboard=keyboard)
    else:
        tg.send(chat_id, body, keyboard=keyboard)


def _load_own_order(connection: sqlite3.Connection, order_id: str, user_id: int) -> sqlite3.Row | None:
    """Loads an order only when it belongs to the caller. Ownership is never assumed."""
    row = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
    if row is None or row["telegram_id"] != user_id:
        return None
    return row


def buyer_paid(chat_id: int, message_id: int, user_id: int, order_id: str, callback_id: str) -> None:
    """The buyer says they paid: settle on-chain, or start collecting a reference."""
    with db.db() as connection:
        order = _load_own_order(connection, order_id, user_id)
        if order is None:
            tg.answer_callback(callback_id, strings.ORDER_NOT_YOURS, alert=True)
            return
        method = payments.method_row(connection, order["method_id"])
        kind = method["kind"] if method else "manual"

        if kind == "manual" or not payments.is_auto_settled(order["method_id"]):
            step = "await_card" if order["method_id"] == "card-to-card" else "await_reference"
            prompt = strings.ASK_CARD_LAST4 if step == "await_card" else (
                strings.ASK_TX_HASH if kind == "onchain" else strings.ASK_REFERENCE
            )
            db.set_step(user_id, step, order["id"])
            tg.answer_callback(callback_id)
            tg.send(chat_id, prompt)
            return

    tg.answer_callback(callback_id, strings.CHECKING)
    _settle_and_report(chat_id, message_id, user_id, order_id)


def _settle_and_report(chat_id: int, message_id: int | None, user_id: int, order_id: str) -> None:
    with db.db() as connection:
        order = _load_own_order(connection, order_id, user_id)
        if order is None:
            return
        try:
            outcome = orders.settle_onchain(connection, order)
        except chain.ChainUnavailable as error:
            log.warning("chain unavailable: %s", error)
            tg.send(chat_id, strings.CHAIN_UNAVAILABLE)
            return

        if outcome == "expired":
            tg.send(chat_id, strings.ORDER_EXPIRED)
            return
        if outcome == "pending":
            tg.send(chat_id, strings.NOT_FOUND_YET + support_suffix())
            return

        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        result = orders.deliver(connection, order)

    if message_id:
        tg.delete_message(chat_id, message_id)
    tg.send(chat_id, f"{strings.PAID_OK}\n\n{result.message}")
    if result.needs_admin:
        notify_admins_delivery(order, result.error)


def cancel_order(chat_id: int, message_id: int, user_id: int, order_id: str, callback_id: str) -> None:
    with db.db() as connection:
        order = _load_own_order(connection, order_id, user_id)
        if order is None or order["status"] not in orders.OPEN_STATUSES:
            tg.answer_callback(callback_id, strings.STALE_BUTTON, alert=True)
            return
        orders.cancel(connection, order)
    tg.answer_callback(callback_id, strings.ORDER_CANCELLED)
    tg.edit(chat_id, message_id, strings.ORDER_CANCELLED)


# ---------------------------------------------------------------- wizard steps


def handle_step(chat_id: int, user: sqlite3.Row, step: str, context: str, text: str) -> bool:
    """
    Feeds a plain text message into whatever the buyer was in the middle of.

    Returns True when the message was consumed. Admin steps are handled in
    `admin.handle_step`, which `main` tries first for an administrator.
    """
    user_id = user["telegram_id"]
    value = orders.normalize_digits(text).strip()

    if step == "await_email":
        if not orders.valid_email(value):
            tg.send(chat_id, strings.BAD_EMAIL)
            return True
        email = value.lower()
        product_id, _, method_id = context.partition("|")
        with db.db() as connection:
            connection.execute(
                "UPDATE users SET email=? WHERE telegram_id=?", (email, user_id)
            )
        db.clear_step(user_id)
        tg.send(chat_id, strings.EMAIL_SAVED.format(email=esc(email)))
        if product_id and method_id:
            _create_after_email(chat_id, user_id, product_id, method_id)
        return True

    if step == "await_card":
        if len(value) != 4 or not value.isdigit():
            tg.send(chat_id, strings.BAD_CARD_LAST4)
            return True
        _submit_review(chat_id, user_id, context, card_last4=value)
        return True

    if step == "await_reference":
        if not 4 <= len(value) <= 128:
            tg.send(chat_id, strings.BAD_REFERENCE)
            return True
        _submit_review(chat_id, user_id, context, reference=value)
        return True

    return False


def _create_after_email(chat_id: int, user_id: int, product_id: str, method_id: str) -> None:
    with db.db() as connection:
        product = products.product_row(connection, product_id)
        method = payments.method_row(connection, method_id)
        if product is None or method is None:
            tg.send(chat_id, strings.STALE_BUTTON)
            return
        try:
            order = orders.create(connection, user_id, product, method)
        except orders.OrderError as error:
            tg.send(chat_id, str(error))
            return
    _present_order(chat_id, order, method)


def _submit_review(chat_id: int, user_id: int, order_id: str, *, card_last4: str = "", reference: str = "") -> None:
    with db.db() as connection:
        order = _load_own_order(connection, order_id, user_id)
        if order is None or order["status"] != "pending":
            db.clear_step(user_id)
            tg.send(chat_id, strings.STALE_BUTTON)
            return
        orders.submit_for_review(connection, order_id, card_last4=card_last4, reference=reference)
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
    db.clear_step(user_id)
    tg.send(chat_id, strings.SUBMITTED_FOR_REVIEW)
    notify_admins_review(order)


# ---------------------------------------------------------------- account


def account(chat_id: int, user_id: int) -> None:
    linked = None
    try:
        linked = moongate.linked_telegram_user(user_id)
    except (moongate.MoonGateUnavailable, moongate.MoonGateNotConfigured):
        pass
    with db.db() as connection:
        if linked:
            connection.execute(
                "UPDATE users SET email=?, backend_user_id=? WHERE telegram_id=?",
                (str(linked.get("email", "")), str(linked.get("user_id", "")), user_id),
            )
        row = connection.execute("SELECT * FROM users WHERE telegram_id=?", (user_id,)).fetchone()
        count = int(connection.execute(
            "SELECT COUNT(*) AS total FROM orders WHERE telegram_id=?", (user_id,)
        ).fetchone()["total"])
    body = strings.ACCOUNT.format(
        telegram_id=strings.fa_digits(user_id),
        email=f"<code>{esc(row['email'])}</code>" if row["email"] else strings.ACCOUNT_NO_EMAIL,
        credits=strings.fa_digits(row["ai_credits"]),
        orders=strings.fa_digits(count),
        created=strings.fa_digits(row["created_at"][:10]),
    )
    tg.send(chat_id, body, keyboard=tg.inline([
        [("🧾 سفارش‌های من", "myorders")],
        [(("✅ متصل به حساب سایت" if linked else "🔗 اتصال به حساب سایت"), "linkhelp")],
    ]))


def link_account(chat_id: int, user: sqlite3.Row, code: str) -> None:
    if not code.strip():
        tg.send(chat_id, strings.LINK_ACCOUNT_HELP)
        return
    try:
        account_row = moongate.link_telegram(
            code,
            int(user["telegram_id"]),
            str(user["username"] or ""),
            str(user["first_name"] or ""),
        )
    except moongate.InvalidLinkCode:
        tg.send(chat_id, strings.LINK_ACCOUNT_INVALID)
        return
    except (moongate.MoonGateUnavailable, moongate.MoonGateNotConfigured):
        tg.send(chat_id, strings.LINK_ACCOUNT_UNAVAILABLE)
        return
    with db.db() as connection:
        connection.execute(
            "UPDATE users SET email=?, backend_user_id=? WHERE telegram_id=?",
            (str(account_row.get("email", "")), str(account_row.get("user_id", "")), user["telegram_id"]),
        )
    tg.send(
        chat_id,
        strings.LINK_ACCOUNT_OK.format(email=esc(str(account_row.get("email", "")))),
        keyboard=main_menu(int(user["telegram_id"])),
    )


def my_orders(chat_id: int, message_id: int, user_id: int) -> None:
    with db.db() as connection:
        rows = connection.execute(
            "SELECT * FROM orders WHERE telegram_id=? ORDER BY created_at DESC LIMIT 15",
            (user_id,),
        ).fetchall()
    if not rows:
        tg.edit(chat_id, message_id, strings.ORDERS_EMPTY)
        return
    lines = [strings.ORDERS_TITLE, ""]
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
    tg.edit(chat_id, message_id, "\n".join(lines).strip())


def ask_email(chat_id: int, user_id: int) -> None:
    db.set_step(user_id, "await_email", "")
    tg.send(chat_id, strings.ASK_MOONGATE_EMAIL)


# ---------------------------------------------------------------- AI


def ai_intro(chat_id: int, user_id: int) -> None:
    row = db.user_row(user_id)
    tg.send(chat_id, strings.AI_INTRO.format(
        credits=strings.fa_digits(row["ai_credits"] if row else 0),
        size=strings.fa_digits(config.credit_token_size()),
    ))


def ai_ask(chat_id: int, user_id: int, prompt: str) -> None:
    if not prompt.strip():
        tg.send(chat_id, strings.AI_ASK_USAGE)
        return
    if not ai.configured():
        tg.send(chat_id, strings.AI_NOT_CONFIGURED)
        return
    if len(prompt) > ai.MAX_PROMPT_CHARS:
        tg.send(chat_id, strings.AI_TOO_LONG)
        return

    row = db.user_row(user_id)
    if not row or row["ai_credits"] <= 0:
        tg.send(chat_id, strings.AI_NO_CREDITS)
        return

    notice = tg.send(chat_id, strings.AI_THINKING)
    try:
        text, input_tokens, output_tokens, model = ai.ask(prompt)
    except ai.AiNotConfigured:
        tg.send(chat_id, strings.AI_NOT_CONFIGURED)
        return
    except ai.AiFailed as error:
        log.warning("AI call failed: %s", error)
        tg.send(chat_id, strings.AI_UNAVAILABLE)
        return
    finally:
        if notice:
            tg.delete_message(chat_id, notice["message_id"])

    spent = ai.credits_for(input_tokens, output_tokens)
    with db.db() as connection:
        # Charging after the answer, and clamping at zero: a user with one credit
        # left who triggers a long answer gets it, and does not go negative.
        connection.execute(
            "UPDATE users SET ai_credits=MAX(0, ai_credits-?) WHERE telegram_id=?",
            (spent, user_id),
        )
        connection.execute(
            """INSERT INTO ai_usage (telegram_id, model, input_tokens, output_tokens, credits, created_at)
               VALUES (?, ?, ?, ?, ?, ?)""",
            (user_id, model, input_tokens, output_tokens, spent, db.iso(db.utc_now())),
        )
        left = int(connection.execute(
            "SELECT ai_credits FROM users WHERE telegram_id=?", (user_id,)
        ).fetchone()["ai_credits"])

    footer = strings.AI_FOOTER.format(
        used=strings.fa_digits(spent), left=strings.fa_digits(left)
    )
    tg.send(chat_id, esc(text) + footer)


# ---------------------------------------------------------------- Stars


def stars_paid(chat_id: int, user_id: int, payload: str, charge_id: str) -> None:
    order_id = payload.split(":", 1)[-1]
    with db.db() as connection:
        order = _load_own_order(connection, order_id, user_id)
        if order is None:
            log.error("Stars payment %s for unknown order %s", charge_id, order_id)
            return
        orders.mark_paid_by_stars(connection, order_id, charge_id)
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        result = orders.deliver(connection, order)
    tg.send(chat_id, f"{strings.PAID_OK}\n\n{result.message}")
    if result.needs_admin:
        notify_admins_delivery(order, result.error)


# ---------------------------------------------------------------- admin notices


def _admin_ids() -> list[int]:
    with db.db() as connection:
        rows = connection.execute(
            "SELECT telegram_id FROM users WHERE role='admin' AND blocked_at IS NULL"
        ).fetchall()
    return sorted({row["telegram_id"] for row in rows} | set(config.bootstrap_admin_ids()))


def notify_admins_review(order: sqlite3.Row) -> None:
    """Pings every admin about an order waiting for a decision."""
    body = (
        "🔎 <b>سفارش تازه در انتظار بررسی</b>\n\n"
        f"{esc(order['title'])} — {strings.money(order['price_cents'])}\n"
        f"شناسه: <code>{esc(order['memo'])}</code>"
    )
    keyboard = tg.inline([[("بررسی", f"rev:{order['id']}")]])
    for admin_id in _admin_ids():
        try:
            tg.send(admin_id, body, keyboard=keyboard)
        except tg.TelegramError as error:
            log.info("admin notice to %s failed: %s", admin_id, error)


def notify_admins_delivery(order: sqlite3.Row, error: str = "") -> None:
    """
    Pings admins about a paid order the bot could not finish on its own.

    The panel's own error is included when there is one: "Marzban has no inbounds"
    tells the admin what to fix, where "delivery failed" starts an investigation.
    """
    template = (
        strings.ADMIN_DELIVERY_FAILED if error else strings.ADMIN_DELIVERY_FAILED_NO_PANEL
    )
    body = template.format(
        title=esc(order["title"]),
        buyer=strings.fa_digits(order["telegram_id"]),
        memo=esc(order["memo"]),
        error=esc(error[:300]),
    )
    for admin_id in _admin_ids():
        try:
            tg.send(admin_id, body)
        except tg.TelegramError as error_sending:
            log.info("admin notice to %s failed: %s", admin_id, error_sending)
