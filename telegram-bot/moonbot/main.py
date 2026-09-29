"""
Entry point: the long-poll loop and the update router.

Long polling rather than a webhook, because a webhook needs a public HTTPS
endpoint with a valid certificate, and this bot needs neither — it makes only
outbound calls, so it runs behind any NAT with no port open.

One update at a time, in order. A store this size has no concurrency problem worth
the complexity of a worker pool, and a serial loop means an order can never be
settled twice by two threads racing.

Run with:  python -m moonbot.main
"""
from __future__ import annotations

import logging
import os
import signal
import sys
import time
from typing import Any

from . import admin, config, db, handlers, orders, strings
from . import telegram as tg

log = logging.getLogger("moonbot")

COMMANDS = [
    ("start", "شروع"),
    ("shop", "خرید"),
    ("account", "حساب من"),
    ("link", "اتصال حساب سایت"),
    ("ask", "پرسش از هوش مصنوعی"),
    ("help", "راهنما"),
]

_running = True

# Expiring orders touches every pending row, so it runs on a timer rather than on
# every poll cycle.
EXPIRY_INTERVAL_SECONDS = 300


def _stop(signum: int, _frame: Any) -> None:
    global _running
    log.info("signal %s received; finishing the current update", signum)
    _running = False


# ---------------------------------------------------------------- routing


def route_message(update: dict[str, Any]) -> None:
    message = update["message"]
    chat = message.get("chat", {})
    if chat.get("type") != "private":
        # A store has no business in a group: orders are per-person and a group
        # member tapping another's button would need an ownership check per button.
        return

    sender = message.get("from") or {}
    if sender.get("is_bot"):
        return

    chat_id = int(chat["id"])
    user = db.touch_user(sender)
    user_id = int(user["telegram_id"])

    if db.is_blocked(user_id):
        tg.send(chat_id, strings.BLOCKED_NOTICE)
        return

    if "successful_payment" in message:
        payment = message["successful_payment"]
        handlers.stars_paid(
            chat_id, user_id,
            str(payment.get("invoice_payload", "")),
            str(payment.get("telegram_payment_charge_id", "")),
        )
        return

    text = str(message.get("text") or "").strip()
    if not text:
        return

    if text.startswith("/"):
        route_command(chat_id, user, text)
        return

    # A pending wizard step claims the message before the menu does. Admin steps
    # are tried first so an admin editing a price is not read as a card number.
    step, context = db.get_step(user_id)
    if step:
        message_id = int(message.get("message_id") or 0) or None
        if db.is_admin(user_id) and admin.handle_step(
            chat_id, user_id, step, context, text, message_id
        ):
            return
        if handlers.handle_step(chat_id, user, step, context, text):
            return

    route_menu(chat_id, user, text)


def route_command(chat_id: int, user: Any, text: str) -> None:
    user_id = int(user["telegram_id"])
    command, _, argument = text.partition(" ")
    command = command.split("@", 1)[0].lower()

    if command == "/start":
        db.clear_step(user_id)
        handlers.start(chat_id, user)
    elif command == "/shop":
        handlers.shop(chat_id)
    elif command == "/account":
        handlers.account(chat_id, user_id)
    elif command == "/link":
        handlers.link_account(chat_id, user, argument)
    elif command == "/ask":
        handlers.ai_ask(chat_id, user_id, argument)
    elif command == "/help":
        handlers.help_text(chat_id)
    elif command == "/cancel":
        db.clear_step(user_id)
        tg.send(chat_id, strings.CANCELLED, keyboard=handlers.main_menu(user_id))
    elif command == "/admin":
        if admin.guard(user_id):
            admin.menu(chat_id)
        else:
            tg.send(chat_id, strings.ADMIN_ONLY)
    else:
        tg.send(chat_id, strings.UNKNOWN, keyboard=handlers.main_menu(user_id))


def route_menu(chat_id: int, user: Any, text: str) -> None:
    user_id = int(user["telegram_id"])
    if text == strings.MENU_SHOP:
        handlers.shop(chat_id)
    elif text == strings.MENU_ACCOUNT:
        handlers.account(chat_id, user_id)
    elif text == strings.MENU_AI:
        handlers.ai_intro(chat_id, user_id)
    elif text == strings.MENU_HELP:
        handlers.help_text(chat_id)
    elif text == strings.MENU_ADMIN and admin.guard(user_id):
        admin.menu(chat_id)
    else:
        tg.send(chat_id, strings.UNKNOWN, keyboard=handlers.main_menu(user_id))


def route_callback(update: dict[str, Any]) -> None:
    query = update["callback_query"]
    callback_id = str(query["id"])
    sender = query.get("from") or {}
    message = query.get("message") or {}
    if not message:
        tg.answer_callback(callback_id, strings.STALE_BUTTON, alert=True)
        return

    chat_id = int(message["chat"]["id"])
    message_id = int(message["message_id"])
    user = db.touch_user(sender)
    user_id = int(user["telegram_id"])
    data = str(query.get("data") or "")

    if db.is_blocked(user_id):
        tg.answer_callback(callback_id, strings.BLOCKED_NOTICE, alert=True)
        return

    if data.startswith(("a:", "ok:", "no:", "rev:")):
        if not admin.guard(user_id):
            tg.answer_callback(callback_id, strings.ADMIN_ONLY, alert=True)
            return
        route_admin_callback(chat_id, message_id, user_id, data, callback_id)
        return

    verb, _, argument = data.partition(":")

    if verb == "shop":
        tg.answer_callback(callback_id)
        handlers.shop(chat_id, message_id)
    elif verb == "kind":
        tg.answer_callback(callback_id)
        handlers.show_kind(chat_id, message_id, argument)
    elif verb == "item":
        tg.answer_callback(callback_id)
        handlers.show_product(chat_id, message_id, argument)
    elif verb == "pay":
        product_id, _, method_id = argument.partition(":")
        tg.answer_callback(callback_id)
        handlers.begin_order(chat_id, message_id, user_id, product_id, method_id)
    elif verb == "paid":
        handlers.buyer_paid(chat_id, message_id, user_id, argument, callback_id)
    elif verb == "kill":
        handlers.cancel_order(chat_id, message_id, user_id, argument, callback_id)
    elif verb == "myorders":
        tg.answer_callback(callback_id)
        handlers.my_orders(chat_id, message_id, user_id)
    elif verb == "setemail":
        tg.answer_callback(callback_id)
        handlers.ask_email(chat_id, user_id)
    elif verb == "linkhelp":
        tg.answer_callback(callback_id)
        handlers.link_account(chat_id, user, "")
    else:
        tg.answer_callback(callback_id, strings.STALE_BUTTON, alert=True)


def route_admin_callback(chat_id: int, message_id: int, user_id: int, data: str, callback_id: str) -> None:
    # Order review shares its prefix with the buyer namespace, so it is matched
    # before the `a:` verbs are split.
    if data.startswith("rev:"):
        tg.answer_callback(callback_id)
        admin.review_detail(chat_id, message_id, data[4:])
        return
    if data.startswith("ok:"):
        admin.approve_order(chat_id, message_id, user_id, data[3:], callback_id)
        return
    if data.startswith("no:"):
        admin.reject_order(chat_id, message_id, user_id, data[3:], callback_id)
        return

    _, _, rest = data.partition(":")
    verb, _, argument = rest.partition(":")
    tg.answer_callback(callback_id)

    if verb == "menu":
        admin.menu(chat_id, message_id)
    elif verb == "prod":
        admin.product_list(chat_id, message_id)
    elif verb == "p":
        admin.product_detail(chat_id, message_id, argument)
    elif verb == "tog":
        admin.toggle_product(chat_id, message_id, argument, callback_id)
    elif verb == "del":
        admin.confirm_delete(chat_id, message_id, argument)
    elif verb == "delyes":
        admin.do_delete(chat_id, message_id, argument, callback_id)
    elif verb in {"ep", "et", "ed", "ey", "es", "ee", "eg"}:
        field = {
            "ep": "price", "et": "title", "ed": "desc", "ey": "payload",
            "es": "stock", "ee": "days", "eg": "traffic",
        }[verb]
        admin.start_edit(chat_id, user_id, argument, field)
    elif verb == "pp":
        admin.pick_panel(chat_id, message_id, argument)
    elif verb == "sp":
        # `a:sp:<product>:<panel>` — the panel id may be empty, meaning "any".
        product_id, _, panel_id = argument.partition(":")
        admin.set_panel(chat_id, message_id, product_id, panel_id, callback_id)
    elif verb == "new":
        admin.start_new_product(chat_id, message_id)
    elif verb == "nk":
        admin.new_product_kind(chat_id, user_id, argument)
    elif verb == "pn":
        admin.panel_list(chat_id, message_id)
    elif verb == "pnl":
        admin.panel_detail(chat_id, message_id, argument)
    elif verb == "pnew":
        admin.start_new_panel(chat_id, message_id)
    elif verb == "pk":
        admin.new_panel_kind(chat_id, user_id, argument)
    elif verb == "pt":
        admin.test_panel(chat_id, message_id, argument, callback_id)
    elif verb == "pg":
        admin.toggle_panel(chat_id, message_id, argument, callback_id)
    elif verb == "ps":
        admin.toggle_panel_tls(chat_id, message_id, argument, callback_id)
    elif verb == "pw":
        admin.start_panel_password(chat_id, user_id, argument)
    elif verb == "pd":
        admin.confirm_delete_panel(chat_id, message_id, argument)
    elif verb == "pdy":
        admin.do_delete_panel(chat_id, message_id, argument, callback_id)
    elif verb == "rev":
        admin.review_list(chat_id, message_id)
    elif verb == "users":
        admin.user_list(chat_id, message_id, int(argument or 0))
    elif verb == "u":
        admin.user_detail(chat_id, message_id, int(argument))
    elif verb == "blk":
        admin.toggle_block(chat_id, message_id, user_id, int(argument), callback_id)
    elif verb == "role":
        admin.toggle_role(chat_id, message_id, user_id, int(argument), callback_id)
    elif verb == "cr":
        db.set_step(user_id, "add_credits", argument)
        tg.send(chat_id, strings.ADMIN_ASK_CREDITS)
    elif verb == "msg":
        db.set_step(user_id, "message_user", argument)
        tg.send(chat_id, strings.ADMIN_ASK_USER_MESSAGE)
    elif verb == "uo":
        admin.user_orders(chat_id, message_id, int(argument))
    elif verb == "find":
        db.set_step(user_id, "find_user", "")
        tg.send(chat_id, strings.ADMIN_FIND_USER)
    elif verb == "pm":
        admin.method_list(chat_id, message_id)
    elif verb == "m":
        admin.method_detail(chat_id, message_id, argument)
    elif verb == "mt":
        admin.toggle_method(chat_id, message_id, argument, callback_id)
    elif verb == "ma":
        admin.start_method_edit(chat_id, user_id, argument, "address")
    elif verb == "mi":
        admin.start_method_edit(chat_id, user_id, argument, "instructions")
    elif verb == "stats":
        admin.stats(chat_id, message_id)
    elif verb == "bc":
        db.set_step(user_id, "broadcast", "")
        tg.send(chat_id, strings.ADMIN_ASK_BROADCAST)
    elif verb == "bcgo":
        step, context = db.get_step(user_id)
        if step == "broadcast_confirm" and context:
            admin.run_broadcast(chat_id, user_id, context)
        else:
            tg.send(chat_id, strings.STALE_BUTTON)


def route_pre_checkout(update: dict[str, Any]) -> None:
    """
    Answers a Stars pre-checkout within Telegram's ten-second window.

    The order is re-validated here rather than trusted from the payload: an order
    that expired between the invoice and the tap must be refused before money
    moves, because refunding Stars is a manual support task.
    """
    query = update["pre_checkout_query"]
    query_id = str(query["id"])
    payload = str(query.get("invoice_payload") or "")
    user_id = int((query.get("from") or {}).get("id", 0))
    order_id = payload.split(":", 1)[-1]

    with db.db() as connection:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
    if order is None or order["telegram_id"] != user_id:
        tg.answer_pre_checkout(query_id, False, "این سفارش پیدا نشد.")
        return
    if order["status"] != "pending":
        tg.answer_pre_checkout(query_id, False, "این سفارش دیگر باز نیست.")
        return
    if db.parse(order["expires_at"]) <= db.utc_now():
        tg.answer_pre_checkout(query_id, False, "این سفارش منقضی شده است.")
        return
    tg.answer_pre_checkout(query_id, True)


def dispatch(update: dict[str, Any]) -> None:
    if "message" in update:
        route_message(update)
    elif "callback_query" in update:
        route_callback(update)
    elif "pre_checkout_query" in update:
        route_pre_checkout(update)


# ---------------------------------------------------------------- loop


def poll_forever() -> None:
    offset = int(db.state_get("update_offset", "0") or "0")
    if offset == 0:
        # First run, or a database that lost its offset: skip whatever queued while
        # the bot was down. Answering a day-old tap on an expired order is noise.
        offset = tg.drop_pending_updates()
        db.state_set("update_offset", str(offset))
        log.info("starting from offset %d", offset)

    last_expiry = 0.0
    backoff = 1

    while _running:
        try:
            updates = tg.get_updates(offset)
            backoff = 1
        except tg.TelegramError as error:
            log.warning("getUpdates failed: %s (retrying in %ds)", error, backoff)
            time.sleep(backoff)
            backoff = min(backoff * 2, 60)
            continue

        for update in updates:
            offset = int(update["update_id"]) + 1
            try:
                dispatch(update)
            except tg.TelegramError as error:
                log.warning("%s: %s", tg.describe_update(update), error)
            except Exception:
                # One malformed update must not end the loop; the offset is still
                # advanced so the same update is not retried forever.
                log.exception("unhandled error on %s", tg.describe_update(update))
            db.state_set("update_offset", str(offset))

        now = time.monotonic()
        if now - last_expiry > EXPIRY_INTERVAL_SECONDS:
            last_expiry = now
            try:
                with db.db() as connection:
                    expired = orders.expire_stale(connection)
                if expired:
                    log.info("expired %d stale order(s)", expired)
            except Exception:
                log.exception("expiry sweep failed")


def main() -> int:
    logging.basicConfig(
        level=os.getenv("MOONBOT_LOG_LEVEL", "INFO").upper(),
        format="%(asctime)s %(levelname)s %(name)s: %(message)s",
    )
    signal.signal(signal.SIGINT, _stop)
    signal.signal(signal.SIGTERM, _stop)

    try:
        config.bot_token()
        admins = config.bootstrap_admin_ids()
    except config.ConfigError as error:
        log.error("%s", error)
        return 2

    db.initialize()

    try:
        identity = tg.me()
    except tg.TelegramError as error:
        log.error("Telegram rejected the token: %s", error)
        return 2
    log.info("signed in as @%s; %d bootstrap admin(s)", identity.get("username", "?"), len(admins))

    try:
        tg.set_commands(COMMANDS)
    except tg.TelegramError as error:
        log.warning("setMyCommands failed: %s", error)

    # Reporting these once at startup saves an operator from discovering at the
    # first sale that a delivery path was never configured.
    from . import ai, moongate, panels, vault
    with db.db() as connection:
        panel_count = len(panels.usable_panels(connection))
    log.info(
        "features — AI: %s, MoonGate: %s, TON wallet: %s, panels: %d, panel key: %s",
        "on" if ai.configured() else "off",
        "on" if moongate.configured() else "off",
        "set" if config.ton_wallet() else "missing",
        panel_count,
        "set" if vault.configured() else "missing",
    )

    poll_forever()
    log.info("stopped")
    return 0


if __name__ == "__main__":
    sys.exit(main())
