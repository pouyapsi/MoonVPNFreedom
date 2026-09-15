"""
Encryption at rest for panel administrator passwords.

A panel password cannot be hashed: the bot has to replay it to mint an API token
on every session. So it is sealed with AES-GCM under a key that lives only in the
environment, which means a stolen copy of `moonbot.db` — the thing an operator
copies around as a backup — yields nothing usable on its own.

Same construction the MoonGate backend uses for server credentials: 32-byte key,
12-byte random nonce prepended to the ciphertext, and a fixed AAD so a value
sealed by some other component cannot be pasted in here and decrypt.

Fail closed: with no key configured, `seal()` raises rather than storing a
password in the clear. Registering a panel is refused until the key exists.
"""
from __future__ import annotations

import base64
import os

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

# Bound to this purpose, so a ciphertext from elsewhere in the project fails to
# open here even under the same key.
AAD = b"moonbot-panel-v1"
NONCE_BYTES = 12


class VaultNotConfigured(RuntimeError):
    """MOONBOT_PANEL_KEY is missing or malformed."""


class VaultCorrupt(RuntimeError):
    """The stored value was not sealed by this key."""


def configured() -> bool:
    try:
        _key()
    except VaultNotConfigured:
        return False
    return True


def _key() -> bytes:
    raw = os.getenv("MOONBOT_PANEL_KEY", "").strip()
    if not raw:
        raise VaultNotConfigured(
            "MOONBOT_PANEL_KEY is not set. Generate one with:\n"
            "  python3 -c \"import base64,os;print(base64.urlsafe_b64encode(os.urandom(32)).decode())\""
        )
    try:
        key = base64.urlsafe_b64decode(raw + "=" * (-len(raw) % 4))
    except (ValueError, TypeError) as error:
        raise VaultNotConfigured("MOONBOT_PANEL_KEY is not valid base64url.") from error
    if len(key) != 32:
        raise VaultNotConfigured(
            f"MOONBOT_PANEL_KEY decodes to {len(key)} bytes; 32 are required."
        )
    return key


def seal(plaintext: str) -> str:
    """Encrypts a password for storage. Returns base64url of nonce || ciphertext."""
    nonce = os.urandom(NONCE_BYTES)
    sealed = AESGCM(_key()).encrypt(nonce, plaintext.encode("utf-8"), AAD)
    return base64.urlsafe_b64encode(nonce + sealed).decode("ascii")


def unseal(token: str) -> str:
    """
    Decrypts a stored password.

    Raises VaultCorrupt when the key has changed since the value was written —
    which is the honest outcome. Silently treating it as an empty password would
    turn a key rotation into "the panel rejected our login", days later.
    """
    try:
        blob = base64.urlsafe_b64decode(token.encode("ascii"))
    except (ValueError, TypeError) as error:
        raise VaultCorrupt("The stored panel password is not valid base64url.") from error
    if len(blob) <= NONCE_BYTES:
        raise VaultCorrupt("The stored panel password is truncated.")
    try:
        opened = AESGCM(_key()).decrypt(blob[:NONCE_BYTES], blob[NONCE_BYTES:], AAD)
    except InvalidTag as error:
        raise VaultCorrupt(
            "The stored panel password does not open with the current "
            "MOONBOT_PANEL_KEY. Re-enter the panel password."
        ) from error
    return opened.decode("utf-8")
