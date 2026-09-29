"""
Configuration for the MoonGate Telegram bot.

Everything is read from the environment at call time, never at import time, so
the module imports on a machine where nothing is configured yet and a corrected
value takes effect on the next restart without an edit to any file in the repo.

No secret has a default. `require()` raises at startup for the three values the
bot cannot invent, which is why `install.sh` asks for them interactively and
writes them to /etc/moongate-bot/bot.env with mode 0600.
"""
from __future__ import annotations

import os


class ConfigError(RuntimeError):
    """A required setting is missing or malformed."""


def setting(name: str, default: str = "") -> str:
    return os.getenv(name, default).strip()


def flag(name: str, default: bool = False) -> bool:
    raw = setting(name, "true" if default else "false").lower()
    return raw in {"1", "true", "yes", "on"}


def integer(name: str, default: int) -> int:
    raw = setting(name, "")
    if raw == "":
        return default
    try:
        return int(raw)
    except ValueError as error:
        raise ConfigError(f"{name} must be a whole number.") from error


def require(name: str) -> str:
    value = setting(name)
    if not value:
        raise ConfigError(f"{name} is required. Run install.sh or edit bot.env.")
    return value


def bot_token() -> str:
    """The token from @BotFather, entered on the server during installation."""
    token = require("MOONBOT_TOKEN")
    # A token is `<digits>:<35 chars>`. Checking the shape here turns a typo into a
    # clear message at startup instead of a 401 on the first getUpdates.
    if ":" not in token or not token.split(":", 1)[0].isdigit():
        raise ConfigError("MOONBOT_TOKEN does not look like a BotFather token.")
    return token


def bootstrap_admin_ids() -> frozenset[int]:
    """
    Numeric Telegram ids that are forced to admin at every startup.

    This is the only way the first administrator is created: the bot has no
    "claim ownership" command, so a stranger who finds the bot cannot become an
    admin by being early. Mirrors MOONVPN_PERMANENT_PLUS_EMAILS in the backend.
    """
    ids: set[int] = set()
    for chunk in setting("MOONBOT_ADMIN_IDS").replace(";", ",").split(","):
        chunk = chunk.strip()
        if not chunk:
            continue
        if not chunk.lstrip("-").isdigit():
            raise ConfigError(f"MOONBOT_ADMIN_IDS holds a non-numeric entry: {chunk!r}")
        ids.add(int(chunk))
    if not ids:
        raise ConfigError("MOONBOT_ADMIN_IDS is required: the bot would have no administrator.")
    return frozenset(ids)


def db_path() -> str:
    return setting("MOONBOT_DB_PATH", "/var/lib/moongate-bot/moonbot.db")


def ton_wallet() -> str:
    """Public receiving address. Public by nature, but still not committed."""
    return setting("MOONBOT_TON_WALLET")


def toncenter_key() -> str:
    return setting("MOONBOT_TONCENTER_KEY")


def anthropic_key() -> str:
    return setting("MOONBOT_ANTHROPIC_KEY")


def anthropic_models() -> dict[str, str]:
    """Model id per tier. Ids are settings so a newer model needs no code change."""
    return {
        "sonnet": setting("MOONBOT_MODEL_SONNET", "claude-sonnet-5"),
        "opus": setting("MOONBOT_MODEL_OPUS", "claude-opus-5"),
    }


def moongate_api() -> str:
    return setting("MOONBOT_MOONGATE_API", "https://moongate.digshop.org").rstrip("/")


def moongate_service_key() -> str:
    """Shared secret used only for the account-linking integration endpoints."""
    return setting("MOONBOT_MOONGATE_SERVICE_KEY")


def moongate_credentials() -> tuple[str, str]:
    """
    The bot's own MoonGate administrator login.

    Used only to look an account up by email and to extend its Plus licence after
    a paid order. Nothing else. Leave both empty to hide the MoonGate product.
    """
    return setting("MOONBOT_MOONGATE_EMAIL"), os.getenv("MOONBOT_MOONGATE_PASSWORD", "")


def support_contact() -> str:
    return setting("MOONBOT_SUPPORT", "")


def credit_token_size() -> int:
    """Tokens covered by one AI credit. Kept a setting so pricing can be tuned."""
    return max(1, integer("MOONBOT_CREDIT_TOKENS", 1000))
