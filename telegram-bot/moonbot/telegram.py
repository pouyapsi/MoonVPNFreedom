"""
Telegram Bot API client.

Long polling over `requests`, no framework. The bot makes only outbound HTTPS
calls, so there is no webhook to expose, no TLS certificate to keep valid and
nothing to firewall.

Everything user-supplied that ends up in a message is escaped by `esc()` and sent
with `parse_mode=HTML`. HTML is used rather than Markdown because a stray `_` in
an email address or a `*` in a note breaks Markdown parsing and Telegram answers
400 for the whole message — escaping four characters is the smaller surface.
"""
from __future__ import annotations

import json
import logging
import time
from typing import Any

import requests

from . import config

log = logging.getLogger("moonbot.telegram")

API_ROOT = "https://api.telegram.org"

# Telegram hard-caps a text message at 4096 UTF-16 code units. Splitting a little
# early leaves room for the ellipsis marker.
MAX_TEXT = 3900


class TelegramError(RuntimeError):
    """A non-retryable API error, already logged."""


def esc(value: Any) -> str:
    """Escapes the four characters Telegram's HTML parser treats as markup."""
    return (
        str(value)
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace('"', "&quot;")
    )


def _call(method: str, payload: dict[str, Any] | None = None, *, timeout: int = 30) -> Any:
    url = f"{API_ROOT}/bot{config.bot_token()}/{method}"
    try:
        response = requests.post(url, json=payload or {}, timeout=timeout)
    except requests.RequestException as error:
        raise TelegramError(f"{method}: {error}") from error

    # 429 carries retry_after; honouring it once is cheaper than being throttled
    # for the rest of the poll loop.
    if response.status_code == 429:
        wait = 1
        try:
            wait = int(response.json().get("parameters", {}).get("retry_after", 1))
        except (ValueError, AttributeError, TypeError):
            pass
        time.sleep(min(wait, 30))
        return _call(method, payload, timeout=timeout)

    try:
        body = response.json()
    except ValueError as error:
        raise TelegramError(f"{method}: non-JSON reply ({response.status_code})") from error

    if not body.get("ok"):
        description = str(body.get("description", ""))
        # "message is not modified" happens whenever a keyboard is re-rendered with
        # identical text — a normal outcome of tapping the same button twice.
        if "message is not modified" in description:
            return None
        raise TelegramError(f"{method}: {description}")
    return body.get("result")


# ---------------------------------------------------------------- sending


def _chunks(text: str) -> list[str]:
    if len(text) <= MAX_TEXT:
        return [text]
    parts, current = [], ""
    for line in text.splitlines(keepends=True):
        if len(current) + len(line) > MAX_TEXT:
            parts.append(current)
            current = ""
        current += line
    if current:
        parts.append(current)
    return parts


def send(
    chat_id: int,
    text: str,
    *,
    keyboard: dict[str, Any] | None = None,
    preview: bool = False,
) -> dict[str, Any] | None:
    """Sends HTML text, splitting anything over the Telegram limit."""
    result = None
    parts = _chunks(text)
    for index, part in enumerate(parts):
        payload: dict[str, Any] = {
            "chat_id": chat_id,
            "text": part,
            "parse_mode": "HTML",
            "link_preview_options": {"is_disabled": not preview},
        }
        # The keyboard belongs to the last chunk, otherwise it scrolls out of view.
        if keyboard and index == len(parts) - 1:
            payload["reply_markup"] = keyboard
        result = _call("sendMessage", payload)
    return result


def edit(chat_id: int, message_id: int, text: str, *, keyboard: dict[str, Any] | None = None) -> None:
    """Replaces a message in place; falls back to a new message when too long."""
    if len(text) > MAX_TEXT:
        send(chat_id, text, keyboard=keyboard)
        return
    payload: dict[str, Any] = {
        "chat_id": chat_id,
        "message_id": message_id,
        "text": text,
        "parse_mode": "HTML",
        "link_preview_options": {"is_disabled": True},
    }
    if keyboard is not None:
        payload["reply_markup"] = keyboard
    _call("editMessageText", payload)


def answer_callback(callback_id: str, text: str = "", *, alert: bool = False) -> None:
    """
    Clears the spinner on an inline button.

    Telegram shows the button as loading until this is called, so it runs even on
    the error paths — a silent failure looks like a frozen bot.
    """
    try:
        _call(
            "answerCallbackQuery",
            {"callback_query_id": callback_id, "text": text[:200], "show_alert": alert},
            timeout=10,
        )
    except TelegramError as error:
        log.debug("answerCallbackQuery failed: %s", error)


def delete_message(chat_id: int, message_id: int) -> None:
    try:
        _call("deleteMessage", {"chat_id": chat_id, "message_id": message_id}, timeout=10)
    except TelegramError:
        # A message older than 48 hours cannot be deleted. Not worth surfacing.
        pass


def set_commands(commands: list[tuple[str, str]]) -> None:
    _call(
        "setMyCommands",
        {"commands": [{"command": name, "description": text} for name, text in commands]},
    )


def me() -> dict[str, Any]:
    return _call("getMe", timeout=15) or {}


# ---------------------------------------------------------------- keyboards


def inline(rows: list[list[tuple[str, str]]]) -> dict[str, Any]:
    """
    Builds an inline keyboard from (label, callback_data) pairs.

    Telegram caps callback_data at 64 bytes and silently rejects the whole keyboard
    when one button exceeds it, which is a miserable thing to debug. Asserting here
    turns that into a traceback at the call site instead.
    """
    keyboard = []
    for row in rows:
        buttons = []
        for label, data in row:
            if data.startswith(("http://", "https://")):
                buttons.append({"text": label, "url": data})
                continue
            encoded = data.encode()
            assert len(encoded) <= 64, f"callback_data too long ({len(encoded)}B): {data}"
            buttons.append({"text": label, "callback_data": data})
        keyboard.append(buttons)
    return {"inline_keyboard": keyboard}


def reply_keyboard(rows: list[list[str]]) -> dict[str, Any]:
    return {
        "keyboard": [[{"text": label} for label in row] for row in rows],
        "resize_keyboard": True,
        "is_persistent": True,
    }


def remove_keyboard() -> dict[str, Any]:
    return {"remove_keyboard": True}


# ---------------------------------------------------------------- Stars


def send_stars_invoice(chat_id: int, title: str, description: str, payload: str, stars: int) -> None:
    """
    Sends a Telegram Stars invoice.

    Stars use the built-in "XTR" currency: `provider_token` must be absent and
    the price is a whole number of Stars, not a fractional amount.
    """
    _call(
        "sendInvoice",
        {
            "chat_id": chat_id,
            "title": title[:32],
            "description": description[:255],
            "payload": payload[:128],
            "currency": "XTR",
            "prices": [{"label": title[:32], "amount": max(1, int(stars))}],
        },
    )


def answer_pre_checkout(query_id: str, ok: bool, message: str = "") -> None:
    """
    Must be answered within ten seconds or Telegram cancels the payment.

    On the refusal path an error message is required by the API, so a fallback is
    substituted rather than sending an empty string.
    """
    payload: dict[str, Any] = {"pre_checkout_query_id": query_id, "ok": ok}
    if not ok:
        payload["error_message"] = message or "This order is no longer available."
    _call("answerPreCheckoutQuery", payload, timeout=10)


# ---------------------------------------------------------------- polling


def get_updates(offset: int, *, timeout: int = 25) -> list[dict[str, Any]]:
    """
    One long-poll cycle.

    `pre_checkout_query` has to be listed explicitly: passing allowed_updates at
    all makes it an allow-list, and a missing entry means Stars payments hang.
    """
    result = _call(
        "getUpdates",
        {
            "offset": offset,
            "timeout": timeout,
            "allowed_updates": [
                "message",
                "callback_query",
                "pre_checkout_query",
                "my_chat_member",
            ],
        },
        # The HTTP timeout must outlive the long-poll timeout or every cycle raises.
        timeout=timeout + 15,
    )
    return list(result or [])


def drop_pending_updates() -> int:
    """
    Returns the offset just past the newest queued update.

    Called once at startup: a bot that was down for a day should not answer a day
    of stale taps whose orders have since expired.
    """
    updates = _call("getUpdates", {"offset": -1, "timeout": 0}, timeout=20) or []
    return (updates[-1]["update_id"] + 1) if updates else 0


def describe_update(update: dict[str, Any]) -> str:
    """Compact one-line log form. Never logs message text — it can hold an address."""
    if "message" in update:
        message = update["message"]
        kind = "text" if "text" in message else next(iter(set(message) - {"chat", "from", "date", "message_id"}), "?")
        return f"message/{kind} from {message.get('from', {}).get('id')}"
    if "callback_query" in update:
        data = update["callback_query"].get("data", "")
        return f"callback:{data.split(':', 1)[0]} from {update['callback_query'].get('from', {}).get('id')}"
    if "pre_checkout_query" in update:
        return f"pre_checkout from {update['pre_checkout_query'].get('from', {}).get('id')}"
    return json.dumps(sorted(update))[:80]
