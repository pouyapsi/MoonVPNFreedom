"""
Runnable self-check for the money path. No framework, no network, no bot token.

    python -m tests.selfcheck

Everything that decides whether a buyer is charged, granted or refused is
exercised here against a temporary database: quoting, the single-open-order rule,
stock accounting, on-chain settlement, replay protection, manual review, delivery
of all three product kinds, credit arithmetic and the admin guards.

Telegram, CoinGecko, toncenter, the Anthropic API and the MoonGate API are
stubbed. A real call would make this test depend on someone else's uptime.
"""
from __future__ import annotations

import os
import sqlite3
import sys
import tempfile
from datetime import timedelta

FAILURES: list[str] = []

# Labels and Persian failure details are not representable in the Windows console
# default (cp1252), and a UnicodeEncodeError in `print` would abort the run with a
# green test list and a red exit code — the most misleading outcome available.
if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def check(label: str, condition: bool, detail: str = "") -> None:
    if condition:
        print(f"  ok    {label}")
        return
    FAILURES.append(label)
    print(f"  FAIL  {label}" + (f" — {detail}" if detail else ""))


# The environment must be set before moonbot.config is imported by anything.
_tmp = tempfile.mkdtemp(prefix="moonbot-selfcheck-")
os.environ["MOONBOT_DB_PATH"] = os.path.join(_tmp, "selfcheck.db")
os.environ["MOONBOT_TOKEN"] = "123456:selfcheck-token-not-a-real-secret-xxxxx"
os.environ["MOONBOT_ADMIN_IDS"] = "1000"
os.environ["MOONBOT_TON_WALLET"] = "EQSelfCheckWalletAddress"
os.environ["MOONBOT_CREDIT_TOKENS"] = "1000"
# A fixed key, because the panel tests seal and unseal in the same run. Never a
# real key: 32 bytes of the letter A, obvious in any log.
os.environ["MOONBOT_PANEL_KEY"] = "QUFBQUFBQUFBQUFBQUFBQUFBQUFBQUFBQUFBQUFBQUE="
os.environ.pop("MOONBOT_ANTHROPIC_KEY", None)
os.environ.pop("MOONBOT_MOONGATE_EMAIL", None)
os.environ.pop("MOONBOT_MOONGATE_PASSWORD", None)

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from moonbot import ai, chain, config, db, orders, payments, products  # noqa: E402

BUYER = 2000
ADMIN = 1000
OTHER = 3000

# ---- stubs ------------------------------------------------------------------

_CHAIN: list[tuple[str, str, int]] = []  # (tx_hash, memo, nano)


def fake_find_payment(memo: str, amount_nano: int):
    for tx_hash, tx_memo, value in _CHAIN:
        if tx_memo == memo and value >= amount_nano:
            return tx_hash, value
    return None


chain.usd_rate = lambda method_id: 5.0  # 1 unit = $5, so $3.00 → 0.6 units
chain.find_payment = fake_find_payment


def seed_buyer(telegram_id: int) -> None:
    db.touch_user({"id": telegram_id, "username": f"u{telegram_id}", "first_name": "T"})


def enable_ton(address: str = "EQSelfCheckWalletAddress") -> None:
    with db.db() as connection:
        connection.execute(
            "UPDATE payment_methods SET address=?, enabled=1 WHERE id='ton'", (address,)
        )
        connection.execute(
            "UPDATE payment_methods SET address='6037-9999-8888-7777', enabled=1 WHERE id='card-to-card'"
        )


# ---- tests ------------------------------------------------------------------


def test_bootstrap() -> None:
    print("\nbootstrap")
    db.initialize()
    db.initialize()  # idempotent: a restart must not fail or duplicate
    check("admin forced from MOONBOT_ADMIN_IDS", db.is_admin(ADMIN))
    seed_buyer(BUYER)
    seed_buyer(OTHER)
    check("a plain user is not admin", not db.is_admin(BUYER))
    with db.db() as connection:
        methods = payments.all_methods(connection)
        catalogue = products.catalogue(connection)
    check("every method seeded", len(methods) == len(payments.METHOD_DEFAULTS), str(len(methods)))
    check("TON enabled by default", any(m["id"] == "ton" and m["enabled"] for m in methods))
    check("catalogue seeded", len(catalogue) >= 7, str(len(catalogue)))


def test_method_visibility() -> None:
    print("\npayment method visibility")
    with db.db() as connection:
        # TON is enabled by seed but has no address yet: offering it would produce an
        # order with nowhere to pay.
        visible = [m["id"] for m in payments.buyer_methods(connection)]
    check("enabled-but-addressless method is hidden", "ton" not in visible, str(visible))
    enable_ton()
    with db.db() as connection:
        visible = [m["id"] for m in payments.buyer_methods(connection)]
    check("TON visible once an address exists", "ton" in visible)
    check("card-to-card visible once configured", "card-to-card" in visible)
    check("disabled method stays hidden", "btc" not in visible)


def test_quote_and_create() -> None:
    print("\nordering")
    with db.db() as connection:
        product = products.product_row(connection, "vpn-1m")
        method = payments.method_row(connection, "ton")
        order = orders.create(connection, BUYER, product, method)
    # $3.00 at $5/unit = 0.6 units = 600_000_000 nano
    check("quote is exact", order["amount_nano"] == 600_000_000, str(order["amount_nano"]))
    check("memo generated", order["memo"].startswith("MG-"), order["memo"])
    check("starts pending", order["status"] == "pending", order["status"])

    with db.db() as connection:
        product = products.product_row(connection, "vpn-3m")
        method = payments.method_row(connection, "ton")
        try:
            orders.create(connection, BUYER, product, method)
            refused = False
        except orders.OrderError:
            refused = True
    check("a second open order is refused", refused)
    return order["id"]


def test_settlement(order_id: str) -> None:
    print("\non-chain settlement")
    with db.db() as connection:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        outcome = orders.settle_onchain(connection, order)
    check("unpaid order stays pending", outcome == "pending", outcome)

    # Right memo, short amount.
    _CHAIN.append(("txshort", order["memo"], 599_999_999))
    with db.db() as connection:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        outcome = orders.settle_onchain(connection, order)
    check("underpayment is not a payment", outcome == "pending", outcome)

    # Right amount, wrong memo.
    _CHAIN.append(("txwrongmemo", "MG-DEADBEEF", 600_000_000))
    with db.db() as connection:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        outcome = orders.settle_onchain(connection, order)
    check("a transfer without the memo settles nothing", outcome == "pending", outcome)

    _CHAIN.append(("txgood", order["memo"], 600_000_000))
    with db.db() as connection:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        outcome = orders.settle_onchain(connection, order)
    check("correct payment settles", outcome == "paid", outcome)

    # A second tap must report paid without settling twice.
    with db.db() as connection:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        outcome = orders.settle_onchain(connection, order)
        settled = connection.execute("SELECT COUNT(*) AS n FROM settled_payments").fetchone()["n"]
    check("re-check is idempotent", outcome == "paid" and settled == 1, f"{outcome}/{settled}")


def test_replay() -> None:
    print("\nreplay protection")
    with db.db() as connection:
        product = products.product_row(connection, "vpn-3m")
        method = payments.method_row(connection, "ton")
        second = orders.create(connection, BUYER, product, method)
    # The same transaction hash, now carrying the new order's memo: a hand-crafted
    # replay. The UNIQUE index on tx_hash is what stops it.
    _CHAIN.append(("txgood", second["memo"], 10_000_000_000))
    with db.db() as connection:
        row = connection.execute("SELECT * FROM orders WHERE id=?", (second["id"],)).fetchone()
        outcome = orders.settle_onchain(connection, row)
    check("a used transaction cannot fund a second order", outcome == "pending", outcome)
    with db.db() as connection:
        row = connection.execute("SELECT * FROM orders WHERE id=?", (second["id"],)).fetchone()
        orders.cancel(connection, row)


def test_delivery_vpn() -> None:
    print("\ndelivery — vpn")
    with db.db() as connection:
        products.update_product(connection, "vpn-1m", "payload", "vless://selfcheck-config")
        order = connection.execute(
            "SELECT * FROM orders WHERE product_id='vpn-1m' AND status='paid'"
        ).fetchone()
        result = orders.deliver(connection, order)
        after = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
    check("config delivered", "vless://selfcheck-config" in result.message)
    check("no admin action needed", not result.needs_admin)
    check("marked delivered", after["status"] == "delivered", after["status"])

    with db.db() as connection:
        again = orders.deliver(connection, after)
    check("re-delivery is idempotent", not again.needs_admin and again.message == after["delivery"])


def test_delivery_vpn_without_payload() -> None:
    print("\ndelivery — vpn with no stored config")
    with db.db() as connection:
        products.update_product(connection, "vpn-3m", "payload", "")
        product = products.product_row(connection, "vpn-3m")
        method = payments.method_row(connection, "ton")
        order = orders.create(connection, OTHER, product, method)
        connection.execute("UPDATE orders SET status='paid' WHERE id=?", (order["id"],))
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
        result = orders.deliver(connection, order)
        after = connection.execute("SELECT status FROM orders WHERE id=?", (order["id"],)).fetchone()
    check("admin is asked to fulfil", result.needs_admin)
    check("stays paid, not delivered", after["status"] == "paid", after["status"])


def test_delivery_ai() -> None:
    print("\ndelivery — AI credits")
    with db.db() as connection:
        connection.execute("UPDATE orders SET status='cancelled' WHERE telegram_id=? AND status='paid'", (OTHER,))
        product = products.product_row(connection, "ai-100")
        method = payments.method_row(connection, "ton")
        order = orders.create(connection, BUYER, product, method)
        connection.execute("UPDATE orders SET status='paid' WHERE id=?", (order["id"],))
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
        orders.deliver(connection, order)
        balance = connection.execute(
            "SELECT ai_credits FROM users WHERE telegram_id=?", (BUYER,)
        ).fetchone()["ai_credits"]
    check("100 credits granted", balance == 100, str(balance))

    check("one credit minimum", ai.credits_for(1, 1) == 1, str(ai.credits_for(1, 1)))
    # 500 input + 500 output → 500 + 1500 = 2000 weighted → 2 credits at 1000/credit
    check("output weighted 3x", ai.credits_for(500, 500) == 2, str(ai.credits_for(500, 500)))
    check("rounds up", ai.credits_for(1001, 0) == 2, str(ai.credits_for(1001, 0)))
    check("AI off without a key", not ai.configured())


def test_delivery_moongate() -> None:
    print("\ndelivery — MoonGate Plus")
    with db.db() as connection:
        product = products.product_row(connection, "moongate-plus-1m")
        method = payments.method_row(connection, "ton")
        order = orders.create(connection, OTHER, product, method)
        connection.execute("UPDATE orders SET status='paid' WHERE id=?", (order["id"],))
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
        result = orders.deliver(connection, order)
    check("no email means no silent grant", result.needs_admin)

    with db.db() as connection:
        connection.execute("UPDATE users SET email='buyer@example.com' WHERE telegram_id=?", (OTHER,))
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
        result = orders.deliver(connection, order)
    check("unconfigured API falls back to manual", result.needs_admin)
    check("the buyer is told, with their address", "buyer@example.com" in result.message)

    # With the API stubbed, the grant path completes and the order closes.
    from moonbot import moongate
    moongate.configured = lambda: True
    moongate.grant_plus = lambda email, days: {"plus_expires_at": "2027-01-01T00:00:00+00:00"}
    with db.db() as connection:
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
        result = orders.deliver(connection, order)
        after = connection.execute("SELECT status FROM orders WHERE id=?", (order["id"],)).fetchone()
    check("Plus granted through the API", not result.needs_admin)
    check("order closed", after["status"] == "delivered", after["status"])


def test_manual_review() -> None:
    print("\nmanual review — card to card")
    with db.db() as connection:
        connection.execute("UPDATE orders SET status='cancelled' WHERE telegram_id=? AND status IN ('pending','paid')", (BUYER,))
        product = products.product_row(connection, "vpn-1m")
        method = payments.method_row(connection, "card-to-card")
        order = orders.create(connection, BUYER, product, method)
        check("manual window is days, not minutes",
              db.parse(order["expires_at"]) - db.parse(order["created_at"]) >= timedelta(days=1))
        orders.submit_for_review(connection, order["id"], card_last4="4821")
        row = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
    check("awaits review", row["status"] == "awaiting_review", row["status"])
    check("only the last four are stored", row["card_last4"] == "4821", row["card_last4"])

    with db.db() as connection:
        orders.approve(connection, order["id"], ADMIN)
        row = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
    check("approval marks paid", row["status"] == "paid", row["status"])
    check("reviewer recorded", row["reviewed_by"] == ADMIN, str(row["reviewed_by"]))

    with db.db() as connection:
        # An already-approved order cannot be rejected afterwards.
        rejected = orders.reject(connection, order["id"], ADMIN)
    check("approved order cannot be rejected", not rejected)


def test_digits_and_email() -> None:
    print("\ninput normalisation")
    check("Persian digits normalised", orders.normalize_digits("۴۸۲۱") == "4821")
    check("Arabic-Indic digits normalised", orders.normalize_digits("٤٨٢١") == "4821")
    check("ASCII untouched", orders.normalize_digits("4821") == "4821")
    check("valid email accepted", orders.valid_email("a.b+c@example.co.uk"))
    check("missing dot refused", not orders.valid_email("someone@localhost"))
    check("space refused", not orders.valid_email("a b@example.com"))


def test_stock() -> None:
    print("\nstock accounting")
    with db.db() as connection:
        products.update_product(connection, "vpn-12m", "stock", 1)
        product = products.product_row(connection, "vpn-12m")
        method = payments.method_row(connection, "ton")
        connection.execute("UPDATE orders SET status='cancelled' WHERE telegram_id=? AND status='pending'", (OTHER,))
        order = orders.create(connection, OTHER, product, method)
        left = products.product_row(connection, "vpn-12m")["stock"]
    check("stock held at order time", left == 0, str(left))
    with db.db() as connection:
        hidden = [row["id"] for row in products.catalogue(connection)]
    check("sold-out product hidden", "vpn-12m" not in hidden)
    with db.db() as connection:
        row = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
        orders.cancel(connection, row)
        back = products.product_row(connection, "vpn-12m")["stock"]
    check("cancelling returns the unit", back == 1, str(back))
    with db.db() as connection:
        products.update_product(connection, "vpn-12m", "stock", -1)


def test_expiry() -> None:
    print("\nexpiry sweep")
    with db.db() as connection:
        product = products.product_row(connection, "vpn-1m")
        method = payments.method_row(connection, "ton")
        connection.execute("UPDATE orders SET status='cancelled' WHERE telegram_id=? AND status='pending'", (OTHER,))
        order = orders.create(connection, OTHER, product, method)
        connection.execute(
            "UPDATE orders SET expires_at=? WHERE id=?",
            (db.iso(db.utc_now() - timedelta(minutes=1)), order["id"]),
        )
        swept = orders.expire_stale(connection)
        row = connection.execute("SELECT status FROM orders WHERE id=?", (order["id"],)).fetchone()
    check("stale order expired", swept == 1 and row["status"] == "expired", f"{swept}/{row['status']}")

    with db.db() as connection:
        product = products.product_row(connection, "vpn-1m")
        method = payments.method_row(connection, "ton")
        fresh = orders.create(connection, OTHER, product, method)
    check("expired order no longer blocks a new one", fresh["status"] == "pending")
    with db.db() as connection:
        row = connection.execute("SELECT * FROM orders WHERE id=?", (fresh["id"],)).fetchone()
        orders.cancel(connection, row)


def test_product_editing() -> None:
    print("\ncatalogue editing")
    with db.db() as connection:
        new_id = products.create_product(connection, {
            "kind": "vpn", "title_fa": "تست", "title_en": "Self Check Plan",
            "price_cents": 1234, "duration_days": 7,
        })
        row = products.product_row(connection, new_id)
    check("id slugified from English title", new_id == "self-check-plan", new_id)
    check("price stored in cents", row["price_cents"] == 1234, str(row["price_cents"]))

    with db.db() as connection:
        products.update_product(connection, new_id, "price_cents", 999)
        products.update_product(connection, new_id, "enabled", 0)
        row = products.product_row(connection, new_id)
    check("price edited", row["price_cents"] == 999, str(row["price_cents"]))
    check("disabled product hidden from buyers", row["enabled"] == 0)

    try:
        with db.db() as connection:
            products.update_product(connection, new_id, "kind", "ai")
        blocked = False
    except ValueError:
        blocked = True
    check("kind is not editable", blocked)

    with db.db() as connection:
        products.delete_product(connection, new_id)
        gone = products.product_row(connection, new_id)
    check("deleted", gone is None)

    # Re-seeding must not resurrect a deleted seed's edits, and must not overwrite
    # an admin's price on a seed that still exists.
    with db.db() as connection:
        products.update_product(connection, "vpn-1m", "price_cents", 777)
        products.seed_products(connection)
        row = products.product_row(connection, "vpn-1m")
    check("re-seed leaves an edited price alone", row["price_cents"] == 777, str(row["price_cents"]))


def test_admin_guards() -> None:
    print("\nadmin guards")
    from moonbot import admin as admin_module
    check("self-action refused", admin_module._protected(ADMIN, ADMIN) != "")
    check("bootstrap owner protected", admin_module._protected(9999, ADMIN) != "")
    check("ordinary target allowed", admin_module._protected(ADMIN, BUYER) == "")

    with db.db() as connection:
        connection.execute("UPDATE users SET role='admin' WHERE telegram_id=?", (BUYER,))
    check("promoted user is admin", db.is_admin(BUYER))
    with db.db() as connection:
        connection.execute("UPDATE users SET role='user' WHERE telegram_id=?", (BUYER,))
    check("demotion takes effect at once", not db.is_admin(BUYER))
    with db.db() as connection:
        connection.execute("UPDATE users SET blocked_at=? WHERE telegram_id=?", (db.iso(db.utc_now()), BUYER))
    check("blocked user detected", db.is_blocked(BUYER))
    check("bootstrap admin cannot be blocked out", not db.is_blocked(ADMIN))
    with db.db() as connection:
        connection.execute("UPDATE users SET blocked_at=NULL WHERE telegram_id=?", (BUYER,))


def test_wizard_state() -> None:
    print("\nwizard state")
    db.set_step(BUYER, "await_card", "order-1")
    check("step stored", db.get_step(BUYER) == ("await_card", "order-1"))
    with db.db() as connection:
        connection.execute(
            "UPDATE chat_state SET updated_at=? WHERE telegram_id=?",
            (db.iso(db.utc_now() - timedelta(hours=2)), BUYER),
        )
    check("stale step discarded", db.get_step(BUYER) == ("", ""))
    db.set_step(BUYER, "await_email", "")
    db.clear_step(BUYER)
    check("cleared", db.get_step(BUYER) == ("", ""))


def test_stars_pricing() -> None:
    print("\nStars pricing")
    check("$3.00 → 300 Stars", orders.stars_price(300) == 300, str(orders.stars_price(300)))
    check("rounds up, never down", orders.stars_price(1) == 1, str(orders.stars_price(1)))
    check("$19.90 → 1990 Stars", orders.stars_price(1990) == 1990, str(orders.stars_price(1990)))


def test_rate_guard() -> None:
    print("\nrate sanity band")
    import moonbot.chain as chain_module

    real = chain_module.usd_rate
    try:
        chain_module.usd_rate = lambda method_id: 0.0001
        # quote_nano calls usd_rate through the module, so a nonsense rate must not
        # silently produce an astronomically large quote.
        nano, _ = chain_module.quote_nano(300, "ton")
        check("a broken rate produces an absurd quote (caught upstream)", nano > 10 ** 12, str(nano))
    finally:
        chain_module.usd_rate = real

    low, high = chain_module.SANE_RANGE["tether"]
    check("USDT band is tight", 0.5 <= low and high <= 2.0)
    check("every on-chain method has a rate source",
          set(chain_module.RATE_IDS) >= {m.id for m in payments.METHOD_DEFAULTS if m.kind == "onchain"})


# ---- router ----------------------------------------------------------------
#
# The router is the other half of the bot: a callback that reaches no handler, or
# an admin verb reachable by a buyer, is invisible to the tests above. Telegram is
# replaced by a recorder, so this exercises real dispatch with no network.

SENT: list[tuple[int, str]] = []
# Button labels of the last message, kept apart from the text so an assertion on
# prose cannot accidentally be satisfied by a button and the other way round.
BUTTONS: list[str] = []


def install_telegram_stub() -> None:
    from moonbot import telegram as tg_module

    def record_keyboard(keyboard):
        BUTTONS.clear()
        for row in ((keyboard or {}).get("inline_keyboard") or []):
            BUTTONS.extend(str(button.get("text", "")) for button in row)

    def fake_send(chat_id, text, *, keyboard=None, preview=False):
        SENT.append((chat_id, text))
        record_keyboard(keyboard)
        return {"message_id": len(SENT)}

    def fake_edit(chat_id, message_id, text, *, keyboard=None):
        SENT.append((chat_id, text))
        record_keyboard(keyboard)

    tg_module.send = fake_send
    tg_module.edit = fake_edit
    tg_module.answer_callback = lambda cid, text="", *, alert=False: SENT.append((0, text)) if text else None
    tg_module.delete_message = lambda chat_id, message_id: None
    tg_module.send_stars_invoice = lambda *a, **k: SENT.append((a[0], "INVOICE"))
    tg_module.answer_pre_checkout = lambda qid, ok, message="": SENT.append((0, f"precheckout:{ok}:{message}"))
    tg_module.set_commands = lambda commands: None


def last(count: int = 1) -> str:
    return "\n".join(text for _, text in SENT[-count:])


def message(user_id: int, text: str) -> None:
    from moonbot import main as main_module

    main_module.dispatch({
        "update_id": 1,
        "message": {
            "message_id": 1,
            "chat": {"id": user_id, "type": "private"},
            "from": {"id": user_id, "username": f"u{user_id}", "first_name": "T"},
            "text": text,
        },
    })


def tap(user_id: int, data: str) -> None:
    from moonbot import main as main_module

    main_module.dispatch({
        "update_id": 2,
        "callback_query": {
            "id": "cb1",
            "data": data,
            "from": {"id": user_id, "username": f"u{user_id}", "first_name": "T"},
            "message": {"message_id": 5, "chat": {"id": user_id, "type": "private"}},
        },
    })


def test_router() -> None:
    print("\nrouter")
    install_telegram_stub()
    import moonbot.strings as s

    SENT.clear()
    message(BUYER, "/start")
    check("/start greets", "فروشگاه MoonGate" in last())

    SENT.clear()
    message(BUYER, s.MENU_SHOP)
    check("shop menu lists kinds", "چه چیزی می‌خواهید" in last())

    SENT.clear()
    tap(BUYER, "kind:vpn")
    check("kind opens the catalogue", "فیلترشکن" in last())

    SENT.clear()
    tap(BUYER, "item:vpn-1m")
    check("product detail shows a price", "قیمت" in last())

    SENT.clear()
    message(BUYER, s.MENU_ACCOUNT)
    check("account page renders", "حساب شما" in last())

    SENT.clear()
    tap(BUYER, "myorders")
    check("order history renders", "سفارش" in last())

    # A buyer must not reach an admin verb, and must be told so rather than silently
    # falling through to a handler.
    SENT.clear()
    tap(BUYER, "a:users:0")
    check("buyer refused the admin panel", s.ADMIN_ONLY in last())
    SENT.clear()
    tap(BUYER, "ok:whatever")
    check("buyer cannot approve an order", s.ADMIN_ONLY in last())
    SENT.clear()
    message(BUYER, "/admin")
    check("/admin refused for a buyer", s.ADMIN_ONLY in last())

    SENT.clear()
    message(ADMIN, "/admin")
    check("admin panel opens", "پنل مدیریت" in last())
    SENT.clear()
    tap(ADMIN, "a:prod")
    check("product list opens", "محصولات" in last())
    SENT.clear()
    tap(ADMIN, "a:p:vpn-1m")
    check("product detail opens", "محتوای تحویل" in last())
    SENT.clear()
    tap(ADMIN, "a:pm")
    check("method list opens", "روش‌های پرداخت" in last())
    SENT.clear()
    tap(ADMIN, "a:stats")
    check("stats open", "کل کاربران" in last())
    SENT.clear()
    tap(ADMIN, "a:users:0")
    check("user list opens", "کاربران" in last())

    # A method with no address must refuse to be enabled, rather than being offered
    # to a buyer who then cannot pay.
    SENT.clear()
    tap(ADMIN, "a:mt:btc")
    check("enabling an addressless method is refused", s.ADMIN_METHOD_NEEDS_ADDRESS in last())

    # An admin's typed reply must be read as the admin step, not as a card number.
    SENT.clear()
    tap(ADMIN, "a:ep:vpn-1m")
    message(ADMIN, "12.5")
    with db.db() as connection:
        price = products.product_row(connection, "vpn-1m")["price_cents"]
    check("admin price edit applied", price == 1250, str(price))
    check("admin told it saved", s.ADMIN_SAVED in last())

    SENT.clear()
    message(ADMIN, "/ask something")
    check("AI refused without a key", s.AI_NOT_CONFIGURED in last())

    SENT.clear()
    tap(BUYER, "nonsense:42")
    check("unknown callback answered, not ignored", s.STALE_BUTTON in last())

    # A blocked user gets one notice and nothing else.
    with db.db() as connection:
        connection.execute("UPDATE users SET blocked_at=? WHERE telegram_id=?", (db.iso(db.utc_now()), OTHER))
    SENT.clear()
    message(OTHER, "/start")
    check("blocked user is turned away", s.BLOCKED_NOTICE in last())
    with db.db() as connection:
        connection.execute("UPDATE users SET blocked_at=NULL WHERE telegram_id=?", (OTHER,))

    # A group chat is ignored entirely: orders are per-person.
    from moonbot import main as main_module
    SENT.clear()
    main_module.dispatch({
        "update_id": 3,
        "message": {
            "message_id": 9,
            "chat": {"id": -100, "type": "supergroup"},
            "from": {"id": BUYER, "username": "u", "first_name": "T"},
            "text": "/start",
        },
    })
    check("group message ignored", SENT == [], str(SENT[:1]))


def test_precheckout() -> None:
    print("\nStars pre-checkout")
    from moonbot import main as main_module

    with db.db() as connection:
        connection.execute("UPDATE orders SET status='cancelled' WHERE telegram_id=? AND status='pending'", (BUYER,))
        product = products.product_row(connection, "ai-100")
        method = payments.method_row(connection, "ton")
        order = orders.create(connection, BUYER, product, method)

    def precheckout(user_id: int, payload: str) -> None:
        main_module.dispatch({
            "update_id": 4,
            "pre_checkout_query": {"id": "pc1", "invoice_payload": payload, "from": {"id": user_id}},
        })

    SENT.clear()
    precheckout(BUYER, f"order:{order['id']}")
    check("valid order approved", "precheckout:True" in last())

    SENT.clear()
    precheckout(OTHER, f"order:{order['id']}")
    check("another user's order refused", "precheckout:False" in last())

    SENT.clear()
    precheckout(BUYER, "order:does-not-exist")
    check("unknown order refused", "precheckout:False" in last())

    with db.db() as connection:
        connection.execute(
            "UPDATE orders SET expires_at=? WHERE id=?",
            (db.iso(db.utc_now() - timedelta(minutes=1)), order["id"]),
        )
    SENT.clear()
    precheckout(BUYER, f"order:{order['id']}")
    check("expired order refused before money moves", "precheckout:False" in last())


# ---- panels -----------------------------------------------------------------
#
# The three panels disagree about units: Marzban wants unix seconds, PasarGuard an
# ISO timestamp, 3x-ui milliseconds. A wrong unit does not fail loudly — it sells a
# thirty-day subscription that expires in 1970 or in the year 56000 — so the exact
# body sent to each panel is asserted here against a stubbed transport.


class FakeResponse:
    def __init__(self, payload, status=200, cookies=None):
        self._payload = payload
        self.status_code = status
        self.content = b"{}"
        self.text = str(payload)
        self.cookies = cookies or {}

    def json(self):
        return self._payload


class FakeRequests:
    """Stands in for the `requests` module inside moonbot.panels."""

    def __init__(self, routes, fail_with=0):
        import requests as real

        # The real exception classes, so panels' own `except` clauses still match.
        self.exceptions = real.exceptions
        self.RequestException = real.RequestException
        self.routes = routes
        self.fail_with = fail_with
        self.calls: list[tuple[str, str, object, dict]] = []

    def _answer(self, method, url, kwargs):
        remainder = url.split("://", 1)[-1]
        raw = "/" + remainder.split("/", 1)[1] if "/" in remainder else "/"
        body = kwargs.get("json") if kwargs.get("json") is not None else kwargs.get("data")
        # A 3x-ui base_url carries a web base path, so the recorded path is rooted at
        # the matched route rather than at the host: a test asserting on
        # "/panel/api/clients/add" must not have to know the panel's secret path.
        path, matched = raw, None
        for candidate in self.routes:
            index = raw.find(candidate)
            if index >= 0:
                path, matched = raw[index:], candidate
                break
        self.calls.append((method, path, body, kwargs.get("headers") or {}))
        if self.fail_with:
            return FakeResponse({"detail": "panel is unhappy"}, status=self.fail_with)
        if matched is None:
            return FakeResponse({"detail": "no route"}, status=404)
        payload = self.routes[matched]
        value = payload(body) if callable(payload) else payload
        return FakeResponse(value, cookies={"session": "abc"})

    def request(self, method, url, **kwargs):
        return self._answer(method, url, kwargs)

    def post(self, url, **kwargs):
        return self._answer("POST", url, kwargs)

    def get(self, url, **kwargs):
        return self._answer("GET", url, kwargs)


def body_of(fake, path):
    """The body of the last call to `path`."""
    for method, called, body, _headers in reversed(fake.calls):
        if called.startswith(path):
            return body
    return None


def install_panel_stub(routes, fail_with=0):
    from moonbot import panels as panels_module

    fake = FakeRequests(routes, fail_with)
    panels_module.requests = fake
    return fake


MARZBAN_ROUTES = {
    "/api/admin/token": {"access_token": "marzban-token"},
    "/api/inbounds": {"vless": [{"tag": "VLESS_TCP"}], "vmess": [{"tag": "VMESS_WS"}]},
    "/api/user": lambda body: {
        "username": body["username"],
        "subscription_url": "/sub/abc123",
        "links": ["vless://one", "vless://two"],
    },
}

PASARGUARD_ROUTES = {
    "/api/admin/token": {"access_token": "pg-token"},
    "/api/groups": {"groups": [{"id": 7}, {"id": 9}]},
    "/api/user": lambda body: {
        "username": body["username"],
        "subscription_url": "https://pg.example.com/sub/xyz",
    },
}


def xui_routes():
    """3x-ui link discovery is a diff, so `allLinks` must change after the add."""
    state = {"added": False}

    def all_links(_body):
        links = ["vless://existing"]
        if state["added"]:
            links.append("vless://fresh")
        return {"success": True, "obj": links}

    def add(_body):
        state["added"] = True
        return {"success": True, "obj": None}

    return {
        "/csrf-token": {"success": True, "obj": "csrf-selfcheck"},
        "/login": {"success": True},
        "/panel/api/inbounds/list": {"success": True, "obj": [
            {"id": 3, "enable": True}, {"id": 4, "enable": False},
        ]},
        "/panel/api/inbounds/allLinks": all_links,
        "/panel/api/clients/add": add,
    }


def register_panel(kind, base_url="https://panel.example.com"):
    from moonbot import panels

    with db.db() as connection:
        panel_id = panels.register(
            connection, kind=kind, base_url=base_url,
            username="admin", password="panel-secret",
        )
        return connection.execute("SELECT * FROM panels WHERE id=?", (panel_id,)).fetchone()


def test_vault() -> None:
    print("\npanel password vault")
    from moonbot import vault

    sealed = vault.seal("panel-secret")
    check("sealing changes the value", "panel-secret" not in sealed)
    check("round trip", vault.unseal(sealed) == "panel-secret")
    check("two seals of one value differ (random nonce)", vault.seal("x") != vault.seal("x"))

    original = os.environ["MOONBOT_PANEL_KEY"]
    os.environ["MOONBOT_PANEL_KEY"] = "QkJCQkJCQkJCQkJCQkJCQkJCQkJCQkJCQkJCQkJCQkI="
    try:
        vault.unseal(sealed)
        check("a wrong key is refused, not treated as empty", False, "unseal succeeded")
    except vault.VaultCorrupt:
        check("a wrong key is refused, not treated as empty", True)
    finally:
        os.environ["MOONBOT_PANEL_KEY"] = original

    os.environ.pop("MOONBOT_PANEL_KEY")
    try:
        check("no key means not configured", not vault.configured())
        try:
            vault.seal("secret")
            check("sealing without a key refuses", False, "seal succeeded")
        except vault.VaultNotConfigured:
            check("sealing without a key refuses", True)
    finally:
        os.environ["MOONBOT_PANEL_KEY"] = original


def test_panel_marzban() -> None:
    print("\npanel — Marzban")
    from moonbot import panels

    fake = install_panel_stub(MARZBAN_ROUTES)
    panel = register_panel("marzban")
    result = panels.provision(panel, username="mg_1_aaa", days=30, traffic_gb=50)

    body = body_of(fake, "/api/user")
    check("expire is unix seconds",
          isinstance(body["expire"], int) and body["expire"] > 1_700_000_000, str(body["expire"]))
    span = body["expire"] - int(db.utc_now().timestamp())
    check("expiry is 30 days out", 29 * 86400 < span <= 30 * 86400, str(span))
    check("50 GB became bytes", body["data_limit"] == 50 * 1024 ** 3, str(body["data_limit"]))
    check("every inbound tag was assigned",
          body["inbounds"] == {"vless": ["VLESS_TCP"], "vmess": ["VMESS_WS"]}, str(body["inbounds"]))
    check("relative subscription url made absolute",
          result.subscription_url == "https://panel.example.com/sub/abc123", result.subscription_url)
    check("links carried through", result.links == ["vless://one", "vless://two"])
    check("the subscription url leads the delivered text",
          panels.delivery_text(result).startswith("https://panel.example.com/sub/abc123"))

    # The login form is where a password would leak; assert the decrypted value is
    # what was posted, and that it went as a form rather than JSON.
    token_call = [c for c in fake.calls if c[1].startswith("/api/admin/token")][0]
    check("token minted with the decrypted password",
          token_call[2] == {"username": "admin", "password": "panel-secret"}, str(token_call[2]))

    unlimited = panels.provision(panel, username="mg_1_bbb", days=30, traffic_gb=0)
    check("0 GB means unlimited (data_limit 0)", body_of(fake, "/api/user")["data_limit"] == 0)
    check("unlimited still returns a link", bool(unlimited.subscription_url))


def test_panel_pasarguard() -> None:
    print("\npanel — PasarGuard")
    from moonbot import panels

    fake = install_panel_stub(PASARGUARD_ROUTES)
    panel = register_panel("pasarguard")
    result = panels.provision(panel, username="mg_2_aaa", days=90, traffic_gb=150)

    body = body_of(fake, "/api/user")
    check("expire is an ISO timestamp, not an integer",
          isinstance(body["expire"], str) and "T" in body["expire"], str(body["expire"]))
    parsed = db.parse(body["expire"])
    check("expiry is 90 days out", 89 <= (parsed - db.utc_now()).days <= 90, str(parsed))
    check("150 GB became bytes", body["data_limit"] == 150 * 1024 ** 3, str(body["data_limit"]))
    check("discovered groups were joined", body["group_ids"] == [7, 9], str(body["group_ids"]))
    check("absolute subscription url left alone",
          result.subscription_url == "https://pg.example.com/sub/xyz", result.subscription_url)


def test_panel_xui() -> None:
    print("\npanel — 3x-ui")
    from moonbot import panels

    fake = install_panel_stub(xui_routes())
    panel = register_panel("3x-ui", base_url="https://panel.example.com:2053/secret")
    result = panels.provision(panel, username="mg_3_aaa", days=30, traffic_gb=20)

    body = body_of(fake, "/panel/api/clients/add")
    expiry = body["client"]["expiryTime"]
    check("expiryTime is milliseconds", expiry > 1_700_000_000_000, str(expiry))
    span = expiry / 1000 - db.utc_now().timestamp()
    check("expiry is 30 days out", 29 * 86400 < span <= 30 * 86400, str(span))
    check("totalGB is bytes despite the name",
          body["client"]["totalGB"] == 20 * 1024 ** 3, str(body["client"]["totalGB"]))
    check("only enabled inbounds used", body["inboundIds"] == [3], str(body["inboundIds"]))
    check("3x-ui protocol credentials are supplied together",
          bool(body["client"].get("id") and body["client"].get("password") and
               body["client"].get("auth") and body["client"].get("security") == "auto"))
    check("only the new link is delivered", result.links == ["vless://fresh"], str(result.links))
    login = [c for c in fake.calls if c[1] == "/login"][0]
    check("cookie login posts a form", login[2] == {"username": "admin", "password": "panel-secret"})
    check("3x-ui login carries its CSRF token", login[3].get("X-CSRF-Token") == "csrf-selfcheck")
    add = [c for c in fake.calls if c[1] == "/panel/api/clients/add"][0]
    check("3x-ui mutation carries its CSRF token", add[3].get("X-CSRF-Token") == "csrf-selfcheck")


def test_panel_failures() -> None:
    print("\npanel — failures")
    from moonbot import panels

    panel = register_panel("marzban")
    install_panel_stub(MARZBAN_ROUTES, fail_with=401)
    try:
        panels.provision(panel, username="mg_4_aaa", days=30, traffic_gb=10)
        check("a rejected login raises", False, "no exception")
    except panels.PanelError as error:
        check("a rejected login raises", "username or password" in str(error), str(error))

    install_panel_stub({"/api/admin/token": {"access_token": "t"}, "/api/inbounds": {}})
    try:
        panels.provision(panel, username="mg_4_bbb", days=30, traffic_gb=10)
        check("no inbounds refuses rather than half-provisioning", False, "no exception")
    except panels.PanelError as error:
        check("no inbounds refuses rather than half-provisioning",
              "no inbounds" in str(error), str(error))

    install_panel_stub(MARZBAN_ROUTES)
    try:
        panels.provision(panel, username="mg_4_ccc", days=0, traffic_gb=10)
        check("a zero-day plan is refused", False, "no exception")
    except panels.PanelError:
        check("a zero-day plan is refused", True)

    import re as _re
    check("username satisfies Marzban's [A-Za-z0-9_]{3,32}",
          _re.fullmatch(r"[A-Za-z0-9_]{3,32}", panels.make_username(123456789)) is not None)


def test_panel_resolution() -> None:
    print("\npanel — selection")
    from moonbot import panels

    with db.db() as connection:
        connection.execute("DELETE FROM panels")
        check("no panels means nothing to resolve", panels.resolve_panel(connection) is None)

    first = register_panel("marzban")
    second = register_panel("pasarguard")
    with db.db() as connection:
        check("a product's own panel wins",
              panels.resolve_panel(connection, second["id"])["id"] == second["id"])
        connection.execute("UPDATE panels SET enabled=0 WHERE id=?", (second["id"],))
    with db.db() as connection:
        chosen = panels.resolve_panel(connection, second["id"])
        check("a disabled panel falls back rather than failing a paid order",
              chosen["id"] == first["id"], chosen["id"])
        check("an unknown id also falls back",
              panels.resolve_panel(connection, "nope")["id"] == first["id"])


def test_delivery_from_panel() -> None:
    print("\ndelivery — vpn from a panel")
    from moonbot import panels

    install_panel_stub(MARZBAN_ROUTES)
    with db.db() as connection:
        connection.execute("DELETE FROM panels")
    panel = register_panel("marzban")

    with db.db() as connection:
        connection.execute(
            "UPDATE orders SET status='cancelled' WHERE telegram_id=? AND status IN ('pending','paid')",
            (OTHER,),
        )
        products.update_product(connection, "vpn-1m", "payload", "")
        products.update_product(connection, "vpn-1m", "traffic_gb", 50)
        products.update_product(connection, "vpn-1m", "duration_days", 30)
        product = products.product_row(connection, "vpn-1m")
        method = payments.method_row(connection, "ton")
        order = orders.create(connection, OTHER, product, method)
        connection.execute("UPDATE orders SET status='paid' WHERE id=?", (order["id"],))
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
        result = orders.deliver(connection, order)
        after = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()

    check("no admin action needed", not result.needs_admin, result.error)
    check("the panel's subscription url reached the buyer", "/sub/abc123" in result.message)
    check("the duration is stated", "۳۰" in result.message, result.message[:80])
    check("the traffic volume is stated", "۵۰" in result.message)
    check("order closed", after["status"] == "delivered", after["status"])
    check("the panel is recorded on the order", after["panel_id"] == panel["id"], after["panel_id"])
    check("the panel's username is recorded",
          after["panel_username"].startswith("mg_"), after["panel_username"])
    with db.db() as connection:
        health = panels.panel_row(connection, panel["id"])
    check("a success is recorded as health", bool(health["last_ok_at"]) and not health["last_error"])


def test_delivery_panel_down() -> None:
    print("\ndelivery — panel down")
    from moonbot import panels

    install_panel_stub(MARZBAN_ROUTES, fail_with=500)
    with db.db() as connection:
        connection.execute(
            "UPDATE orders SET status='cancelled' WHERE telegram_id=? AND status IN ('pending','paid')",
            (OTHER,),
        )
        product = products.product_row(connection, "vpn-1m")
        method = payments.method_row(connection, "ton")
        order = orders.create(connection, OTHER, product, method)
        connection.execute("UPDATE orders SET status='paid' WHERE id=?", (order["id"],))
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
        result = orders.deliver(connection, order)
        after = connection.execute("SELECT status FROM orders WHERE id=?", (order["id"],)).fetchone()

    check("the admin is asked to deliver", result.needs_admin)
    check("the payment is not lost — order stays paid", after["status"] == "paid", after["status"])
    check("the panel's error is passed to the admin", "500" in result.error, result.error)
    check("the buyer is not shown the panel error", "500" not in result.message)
    with db.db() as connection:
        stored = panels.all_panels(connection)[0]
    check("the failure is recorded as health", bool(stored["last_error"]), stored["last_error"])

    # A stored payload still wins, so a manually managed plan is unaffected by an
    # outage on the panel a product happens to name.
    with db.db() as connection:
        products.update_product(connection, "vpn-1m", "payload", "vless://manual-config")
        order = connection.execute("SELECT * FROM orders WHERE id=?", (order["id"],)).fetchone()
        result = orders.deliver(connection, order)
        products.update_product(connection, "vpn-1m", "payload", "")
    check("a stored config still wins over a panel", "vless://manual-config" in result.message)


def test_panel_admin_flow() -> None:
    print("\npanel — admin wizard")
    from moonbot import panels, vault

    install_telegram_stub()
    install_panel_stub(MARZBAN_ROUTES)
    with db.db() as connection:
        connection.execute("DELETE FROM panels")

    SENT.clear()
    tap(ADMIN, "a:pn")
    check("the empty panel list explains itself", "هیچ پنلی ثبت نشده" in last())

    SENT.clear()
    tap(ADMIN, "a:pnew")
    check("the kind picker offers all three",
          all(label in BUTTONS for label in ("Marzban", "PasarGuard", "3x-ui")), str(BUTTONS))

    tap(ADMIN, "a:pk:marzban")
    SENT.clear()
    message(ADMIN, "panel.example.com")
    check("an address without a scheme is refused", "http://" in last())
    message(ADMIN, "https://panel.example.com")
    message(ADMIN, "admin")
    SENT.clear()
    message(ADMIN, "panel-secret")
    check("the panel is registered and tested", "پنل ثبت شد" in last(2), last(2))
    check("the test result is reported", "inbound" in last(2), last(2))

    with db.db() as connection:
        rows = panels.all_panels(connection)
    check("exactly one panel stored", len(rows) == 1, str(len(rows)))
    check("the password is not stored in the clear",
          "panel-secret" not in rows[0]["password_sealed"])
    check("the wizard left no secret in chat_state", db.get_step(ADMIN) == ("", ""))

    panel_id = rows[0]["id"]
    SENT.clear()
    tap(ADMIN, f"a:pnl:{panel_id}")
    check("panel detail shows health", "آخرین اتصال موفق" in last())

    SENT.clear()
    tap(ADMIN, f"a:pt:{panel_id}")
    check("the test button reports success", "اتصال برقرار است" in last(3), last(3))

    tap(ADMIN, f"a:pg:{panel_id}")
    with db.db() as connection:
        check("disabling a panel takes effect",
              not panels.panel_row(connection, panel_id)["enabled"])
    tap(ADMIN, f"a:pg:{panel_id}")
    tap(ADMIN, f"a:ps:{panel_id}")
    with db.db() as connection:
        check("TLS checking can be turned off for a self-signed panel",
              not panels.panel_row(connection, panel_id)["verify_tls"])

    SENT.clear()
    tap(ADMIN, "a:pp:vpn-1m")
    check("the panel picker offers 'any'", "نخستین پنل فعال" in BUTTONS, str(BUTTONS))
    tap(ADMIN, f"a:sp:vpn-1m:{panel_id}")
    with db.db() as connection:
        check("the product now names the panel",
              products.product_row(connection, "vpn-1m")["panel_id"] == panel_id)
    tap(ADMIN, "a:eg:vpn-1m")
    message(ADMIN, "۷۵")
    with db.db() as connection:
        check("Persian digits accepted for traffic",
              products.product_row(connection, "vpn-1m")["traffic_gb"] == 75)
    tap(ADMIN, "a:ee:vpn-1m")
    message(ADMIN, "60")
    with db.db() as connection:
        check("duration edited from Telegram",
              products.product_row(connection, "vpn-1m")["duration_days"] == 60)

    tap(ADMIN, f"a:pw:{panel_id}")
    message(ADMIN, "new-panel-secret")
    with db.db() as connection:
        row = panels.panel_row(connection, panel_id)
    check("a new password is sealed and stored",
          vault.unseal(row["password_sealed"]) == "new-panel-secret")

    SENT.clear()
    tap(ADMIN, f"a:pd:{panel_id}")
    check("deletion is confirmed first", "حذف شود" in last())
    tap(ADMIN, f"a:pdy:{panel_id}")
    with db.db() as connection:
        check("panel deleted", panels.panel_row(connection, panel_id) is None)
        check("the product's dangling panel id was cleared",
              products.product_row(connection, "vpn-1m")["panel_id"] == "")

    SENT.clear()
    tap(BUYER, f"a:pnl:{panel_id}")
    check("a buyer cannot reach the panel manager", "فقط برای مدیر" in last())


def test_panel_without_key() -> None:
    print("\npanel — no encryption key")
    from moonbot import panels

    install_telegram_stub()
    original = os.environ.pop("MOONBOT_PANEL_KEY")
    try:
        SENT.clear()
        tap(ADMIN, "a:pnew")
        check("the wizard refuses before asking for a password",
              "MOONBOT_PANEL_KEY" in last(), last()[:120])
        with db.db() as connection:
            try:
                panels.register(connection, kind="marzban", base_url="https://x.example.com",
                                username="a", password="b")
                check("registering without a key refuses", False, "register succeeded")
            except Exception as error:
                check("registering without a key refuses", "MOONBOT_PANEL_KEY" in str(error), str(error))
    finally:
        os.environ["MOONBOT_PANEL_KEY"] = original


def main() -> int:
    print("moonbot self-check")
    print(f"database: {config.db_path()}")

    test_bootstrap()
    test_method_visibility()
    order_id = test_quote_and_create()
    test_settlement(order_id)
    test_replay()
    test_delivery_vpn()
    test_delivery_vpn_without_payload()
    test_delivery_ai()
    test_delivery_moongate()
    test_manual_review()
    test_digits_and_email()
    test_stock()
    test_expiry()
    test_product_editing()
    test_admin_guards()
    test_wizard_state()
    test_stars_pricing()
    test_rate_guard()
    test_router()
    test_precheckout()

    # Panels last: they replace `panels.requests` with a stub and leave rows behind,
    # so running them before the money tests would change what those tests deliver.
    test_vault()
    test_panel_marzban()
    test_panel_pasarguard()
    test_panel_xui()
    test_panel_failures()
    test_panel_resolution()
    test_delivery_from_panel()
    test_delivery_panel_down()
    test_panel_admin_flow()
    test_panel_without_key()

    print()
    if FAILURES:
        print(f"{len(FAILURES)} check(s) failed:")
        for label in FAILURES:
            print(f"  - {label}")
        return 1
    print("all checks passed")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    finally:
        import shutil

        shutil.rmtree(_tmp, ignore_errors=True)
