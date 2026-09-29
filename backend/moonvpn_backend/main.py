from __future__ import annotations

import base64
import hashlib
import hmac
import json
import math
import os
import re
import secrets
import sqlite3
import time
import uuid
from contextlib import contextmanager
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

import google.auth
import requests
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from fastapi import Depends, FastAPI, File, Form, Header, HTTPException, Response, UploadFile, status
from fastapi.responses import FileResponse, PlainTextResponse
from google.auth.transport.requests import AuthorizedSession
from pydantic import BaseModel, Field

from . import mailer
from . import payments
from . import domain_quotes
from . import auth_rate_limit
from . import support_chat
from . import account_deletion_requests
from .moongate_site import builtin_site_enabled
from .moongate_site import router as moongate_site_router

APP_VERSION = "0.1.0"
FREE_VALIDITY_DAYS = 7
PLUS_VALIDITY_DAYS = 30
PLUS_PRICE_NANO_TON = 4_000_000_000
AUTH_SESSION_DAYS = 30
TEMPORARY_PASSWORD_HOURS = 24
PACKAGE_NAME = os.getenv("ANDROID_PACKAGE_NAME", "com.moonvpn.freedom")
DB_PATH = Path(
    os.getenv(
        "MOONGATE_DB_PATH",
        os.getenv("MOONVPN_DB_PATH", "/var/lib/moongate-backend/moongate.db"),
    )
)
MASTER_KEY = base64.urlsafe_b64decode(os.environ["MOONVPN_MASTER_KEY"])
TOKEN_KEY = base64.urlsafe_b64decode(os.environ["MOONVPN_TOKEN_KEY"])
DEVICE_HASH_KEY = base64.urlsafe_b64decode(os.environ["MOONVPN_DEVICE_HASH_KEY"])
GOOGLE_CLOUD_PROJECT = os.getenv("GOOGLE_CLOUD_PROJECT", "")
TON_WALLET = os.getenv(
    "MOONVPN_TON_WALLET",
    "UQDkEMtTVrL9RjaWEdANbp3cSVqLhKFcGRrUPOOuDa2YYk9u",
)
TONCENTER_API_KEY = os.getenv("MOONGATE_TONCENTER_API_KEY", "").strip()
ALLOW_TEST_INTEGRITY = os.getenv("MOONVPN_ALLOW_TEST_INTEGRITY", "false").lower() == "true"
PERMANENT_PLUS_EMAILS = {
    value.strip().lower()
    for value in os.getenv(
        "MOONVPN_PERMANENT_PLUS_EMAILS",
        "",
    ).split(",")
    if value.strip()
}
OWNER_EMAIL = os.getenv("MOONVPN_OWNER_EMAIL", "").strip().lower()
OWNER_USERNAME = os.getenv("MOONVPN_OWNER_USERNAME", "pouya").strip().lower()
OWNER_PASSWORD_HASH = os.getenv("MOONVPN_OWNER_PASSWORD_HASH", "").strip()
if OWNER_EMAIL:
    PERMANENT_PLUS_EMAILS.add(OWNER_EMAIL)
REQUIRE_EMAIL_VERIFICATION = (
    os.getenv("MOONGATE_REQUIRE_EMAIL_VERIFICATION", "true").strip().lower() == "true"
)
ACME_WEBROOT = Path(
    os.getenv(
        "MOONGATE_ACME_WEBROOT",
        os.getenv("MOONVPN_ACME_WEBROOT", "/var/lib/moongate-backend/acme"),
    )
).resolve()

# Uploaded release files live outside the web root so nginx cannot execute or list
# them; every download is served by this process from a resolved, whitelisted path.
RELEASE_DIR = Path(
    os.getenv("MOONGATE_RELEASE_DIR", "/var/lib/moongate-backend/releases")
).resolve()
RELEASE_MAX_BYTES = int(os.getenv("MOONGATE_RELEASE_MAX_BYTES", str(200 * 1024 * 1024)))

# Public app screenshots are administered through the authenticated site panel.
# They stay outside the web root and are streamed through a narrow endpoint, just
# like APK releases. SVG is intentionally unsupported because it can execute
# script when embedded as an image in some browser contexts.
SCREENSHOT_DIR = Path(
    os.getenv("MOONGATE_SCREENSHOT_DIR", "/var/lib/moongate-backend/screenshots")
).resolve()
SCREENSHOT_MAX_BYTES = int(os.getenv("MOONGATE_SCREENSHOT_MAX_BYTES", str(8 * 1024 * 1024)))
TELEGRAM_BOT_SERVICE_KEY = os.getenv("MOONGATE_TELEGRAM_BOT_SERVICE_KEY", "").strip()
TELEGRAM_LINK_TTL_MINUTES = 10

# Verification codes: short window, few attempts, and a floor between two sends so
# the mail relay cannot be used as an amplifier.
VERIFICATION_CODE_TTL_MINUTES = mailer.CODE_TTL_MINUTES
VERIFICATION_MAX_ATTEMPTS = 5
VERIFICATION_RESEND_SECONDS = 60
PLUS_PRICE_USD_CENTS = 199

if len(MASTER_KEY) != 32 or len(TOKEN_KEY) < 32 or len(DEVICE_HASH_KEY) < 32:
    raise RuntimeError("Backend keys must decode to at least 32 bytes; master key must be exactly 32 bytes.")

app = FastAPI(
    title="MoonGate Backend",
    version=APP_VERSION,
    docs_url=None,
    redoc_url=None,
)

# The Astro site owns `/` and `/privacy` in production; the inline pages in
# moongate_site.py are mounted only when a deployment has no static site.
if builtin_site_enabled():
    app.include_router(moongate_site_router)


def utc_now() -> datetime:
    return datetime.now(timezone.utc)


def canonical_json(value: Any) -> bytes:
    return json.dumps(value, sort_keys=True, separators=(",", ":")).encode()


def device_hash(installation_id: str) -> str:
    return hmac.new(DEVICE_HASH_KEY, installation_id.encode(), hashlib.sha256).hexdigest()


def encrypt_json(value: dict[str, Any]) -> str:
    nonce = secrets.token_bytes(12)
    ciphertext = AESGCM(MASTER_KEY).encrypt(nonce, canonical_json(value), b"moonvpn-server-v1")
    return base64.urlsafe_b64encode(nonce + ciphertext).decode()


def decrypt_json(value: str) -> dict[str, Any]:
    raw = base64.urlsafe_b64decode(value)
    plaintext = AESGCM(MASTER_KEY).decrypt(raw[:12], raw[12:], b"moonvpn-server-v1")
    return json.loads(plaintext)


def sign_token(payload: dict[str, Any]) -> str:
    encoded = base64.urlsafe_b64encode(canonical_json(payload)).decode().rstrip("=")
    signature = hmac.new(TOKEN_KEY, encoded.encode(), hashlib.sha256).digest()
    return f"{encoded}.{base64.urlsafe_b64encode(signature).decode().rstrip('=')}"


def verify_token(token: str) -> dict[str, Any]:
    try:
        encoded, supplied = token.split(".", 1)
        expected = base64.urlsafe_b64encode(
            hmac.new(TOKEN_KEY, encoded.encode(), hashlib.sha256).digest()
        ).decode().rstrip("=")
        if not hmac.compare_digest(expected, supplied):
            raise ValueError("signature")
        payload = json.loads(base64.urlsafe_b64decode(encoded + "=" * (-len(encoded) % 4)))
        if int(payload["exp"]) <= int(time.time()):
            raise ValueError("expired")
        return payload
    except (KeyError, ValueError, json.JSONDecodeError):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Account session is invalid or expired.")


def hash_password(password: str, *, iterations: int = 310_000) -> str:
    salt = secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, iterations)
    return "pbkdf2_sha256${}${}${}".format(
        iterations,
        base64.urlsafe_b64encode(salt).decode().rstrip("="),
        base64.urlsafe_b64encode(digest).decode().rstrip("="),
    )


def verify_password(password: str, encoded: str) -> bool:
    try:
        algorithm, raw_iterations, raw_salt, raw_digest = encoded.split("$", 3)
        if algorithm != "pbkdf2_sha256":
            return False
        iterations = int(raw_iterations)
        salt = base64.urlsafe_b64decode(raw_salt + "=" * (-len(raw_salt) % 4))
        expected = base64.urlsafe_b64decode(raw_digest + "=" * (-len(raw_digest) % 4))
        actual = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, iterations)
        return hmac.compare_digest(actual, expected)
    except (ValueError, TypeError):
        return False


def normalize_email(value: str) -> str:
    email = value.strip().lower()
    if not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", email):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Enter a valid email address.")
    return email


def normalize_username(value: str) -> str:
    username = value.strip().lower()
    if not re.fullmatch(r"[a-z0-9][a-z0-9_.-]{2,31}", username):
        raise HTTPException(
            status.HTTP_422_UNPROCESSABLE_ENTITY,
            "Username must be 3-32 characters and use letters, numbers, dot, dash or underscore.",
        )
    return username


def validate_account_password(value: str) -> None:
    if len(value) < 10 or len(value) > 128:
        raise HTTPException(
            status.HTTP_422_UNPROCESSABLE_ENTITY,
            "Password must contain between 10 and 128 characters.",
        )


@contextmanager
def db():
    DB_PATH.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    connection = sqlite3.connect(DB_PATH)
    connection.row_factory = sqlite3.Row
    connection.execute("PRAGMA journal_mode=WAL")
    connection.execute("PRAGMA foreign_keys=ON")
    try:
        yield connection
        connection.commit()
    finally:
        connection.close()


def initialize_database() -> None:
    with db() as connection:
        auth_rate_limit.initialize(connection)
        connection.executescript(
            """
            CREATE TABLE IF NOT EXISTS installations (
                id TEXT PRIMARY KEY,
                device_hash TEXT NOT NULL UNIQUE,
                created_at TEXT NOT NULL,
                free_claimed_at TEXT,
                free_expires_at TEXT,
                plus_expires_at TEXT
            );
            CREATE TABLE IF NOT EXISTS managed_servers (
                id TEXT PRIMARY KEY,
                installation_id TEXT NOT NULL,
                display_name TEXT NOT NULL,
                host TEXT NOT NULL,
                panel_type TEXT NOT NULL,
                encrypted_details TEXT NOT NULL,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL,
                FOREIGN KEY (installation_id) REFERENCES installations(id) ON DELETE CASCADE
            );
            CREATE INDEX IF NOT EXISTS managed_servers_installation
                ON managed_servers(installation_id);
            CREATE TABLE IF NOT EXISTS payment_intents (
                id TEXT PRIMARY KEY,
                installation_id TEXT NOT NULL,
                purpose TEXT NOT NULL,
                memo TEXT NOT NULL UNIQUE,
                amount_nano_ton INTEGER NOT NULL,
                status TEXT NOT NULL,
                transaction_hash TEXT UNIQUE,
                created_at TEXT NOT NULL,
                verified_at TEXT,
                FOREIGN KEY (installation_id) REFERENCES installations(id)
            );
            CREATE TABLE IF NOT EXISTS purchase_orders (
                id TEXT PRIMARY KEY,
                product TEXT NOT NULL,
                email TEXT NOT NULL,
                note TEXT NOT NULL,
                usd_cents INTEGER NOT NULL,
                ton_usd TEXT NOT NULL,
                amount_nano_ton INTEGER NOT NULL,
                memo TEXT NOT NULL UNIQUE,
                status TEXT NOT NULL,
                transaction_hash TEXT UNIQUE,
                created_at TEXT NOT NULL,
                expires_at TEXT NOT NULL,
                verified_at TEXT
            );
            CREATE TABLE IF NOT EXISTS plus_licenses (
                id TEXT PRIMARY KEY,
                expires_at TEXT NOT NULL,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS plus_payments (
                transaction_hash TEXT PRIMARY KEY,
                memo TEXT NOT NULL UNIQUE,
                license_id TEXT NOT NULL,
                amount_nano_ton INTEGER NOT NULL,
                verified_at TEXT NOT NULL,
                FOREIGN KEY (license_id) REFERENCES plus_licenses(id)
            );
            CREATE TABLE IF NOT EXISTS users (
                id TEXT PRIMARY KEY,
                email TEXT NOT NULL UNIQUE,
                username TEXT NOT NULL UNIQUE,
                password_hash TEXT NOT NULL,
                created_at TEXT NOT NULL,
                last_login_at TEXT
            );
            CREATE TABLE IF NOT EXISTS telegram_account_links (
                user_id TEXT PRIMARY KEY,
                telegram_id INTEGER NOT NULL UNIQUE,
                telegram_username TEXT NOT NULL DEFAULT '',
                telegram_first_name TEXT NOT NULL DEFAULT '',
                linked_at TEXT NOT NULL,
                FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE
            );
            CREATE TABLE IF NOT EXISTS telegram_link_codes (
                user_id TEXT PRIMARY KEY,
                code_hash TEXT NOT NULL UNIQUE,
                expires_at TEXT NOT NULL,
                created_at TEXT NOT NULL,
                FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE
            );
            CREATE TABLE IF NOT EXISTS account_servers (
                user_id TEXT NOT NULL,
                client_id TEXT NOT NULL,
                encrypted_details TEXT,
                updated_at TEXT NOT NULL,
                deleted_at TEXT,
                PRIMARY KEY (user_id, client_id),
                FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
            );
            CREATE TABLE IF NOT EXISTS email_verifications (
                email TEXT PRIMARY KEY,
                code_hash TEXT NOT NULL,
                purpose TEXT NOT NULL,
                expires_at TEXT NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 0,
                created_at TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS payment_methods (
                id TEXT PRIMARY KEY,
                kind TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 0,
                address TEXT NOT NULL DEFAULT '',
                network TEXT NOT NULL DEFAULT '',
                instructions TEXT NOT NULL DEFAULT '',
                requires_plus_days INTEGER NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL DEFAULT 0,
                updated_at TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS app_releases (
                id TEXT PRIMARY KEY,
                version_name TEXT NOT NULL,
                version_code INTEGER NOT NULL,
                file_name TEXT NOT NULL,
                stored_name TEXT NOT NULL,
                size_bytes INTEGER NOT NULL,
                sha256 TEXT NOT NULL,
                release_notes_fa TEXT NOT NULL DEFAULT '',
                release_notes_en TEXT NOT NULL DEFAULT '',
                published_at TEXT NOT NULL,
                is_current INTEGER NOT NULL DEFAULT 0
            );
            CREATE TABLE IF NOT EXISTS app_screenshots (
                id TEXT PRIMARY KEY,
                stored_name TEXT NOT NULL UNIQUE,
                media_type TEXT NOT NULL,
                size_bytes INTEGER NOT NULL,
                sha256 TEXT NOT NULL,
                alt_fa TEXT NOT NULL,
                alt_en TEXT NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                uploaded_at TEXT NOT NULL
            );
            """
        )

        # Columns added after the first release. SQLite has no `ADD COLUMN IF NOT
        # EXISTS`, so each one is attempted and a duplicate-column error ignored.
        # `added` records which ones were new on this run, so a back-fill can run
        # exactly once rather than on every restart.
        added: set[tuple[str, str]] = set()
        for table, column, definition in (
            ("users", "role", "TEXT NOT NULL DEFAULT 'user'"),
            ("users", "email_verified_at", "TEXT"),
            ("users", "disabled_at", "TEXT"),
            ("users", "must_change_password", "INTEGER NOT NULL DEFAULT 0"),
            ("users", "temporary_password_expires_at", "TEXT"),
            ("users", "session_version", "INTEGER NOT NULL DEFAULT 0"),
            ("purchase_orders", "user_id", "TEXT"),
            ("purchase_orders", "method_id", "TEXT"),
            ("purchase_orders", "receipt_path", "TEXT"),
            ("purchase_orders", "card_last4", "TEXT"),
            ("purchase_orders", "reference", "TEXT"),
            ("purchase_orders", "reviewed_by", "TEXT"),
            ("purchase_orders", "reviewed_at", "TEXT"),
            ("purchase_orders", "admin_note", "TEXT"),
        ):
            try:
                connection.execute(f"ALTER TABLE {table} ADD COLUMN {column} {definition}")
                added.add((table, column))
            except sqlite3.OperationalError as error:
                if "duplicate column name" not in str(error).lower():
                    raise

        if ("users", "email_verified_at") in added:
            # Accounts that existed before confirmation was introduced were created
            # legitimately, and their owners never had a code to enter. Treating
            # them as confirmed is the only correct answer: the alternative locks
            # every existing user out of an installation that is being upgraded.
            # This runs only on the release that adds the column.
            connection.execute(
                "UPDATE users SET email_verified_at=COALESCE(created_at, ?) "
                "WHERE email_verified_at IS NULL",
                (utc_now().isoformat(),),
            )

        connection.executescript(
            """
            CREATE INDEX IF NOT EXISTS purchase_orders_user ON purchase_orders(user_id);
            CREATE INDEX IF NOT EXISTS purchase_orders_status ON purchase_orders(status);
            CREATE INDEX IF NOT EXISTS account_servers_user ON account_servers(user_id);
            CREATE UNIQUE INDEX IF NOT EXISTS app_releases_one_current
                ON app_releases(is_current) WHERE is_current = 1;
            CREATE INDEX IF NOT EXISTS app_screenshots_order
                ON app_screenshots(sort_order, uploaded_at, id);
            """
        )

        # Seeding never overwrites a row an admin has edited: a method already in the
        # table keeps its address and on/off state, and a method added to the module
        # later shows up (disabled) on the next restart.
        now_iso = utc_now().isoformat()
        for default in payments.PAYMENT_METHOD_DEFAULTS:
            connection.execute(
                """INSERT OR IGNORE INTO payment_methods
                   (id, kind, enabled, address, network, instructions,
                    requires_plus_days, sort_order, updated_at)
                   VALUES (?, ?, ?, '', ?, '', ?, ?, ?)""",
                (
                    default.id,
                    default.kind,
                    1 if default.enabled_by_default else 0,
                    default.network,
                    default.requires_plus_days,
                    default.sort_order,
                    now_iso,
                ),
            )
            # The tenure gate is policy, not admin-editable data, so it is re-applied.
            connection.execute(
                "UPDATE payment_methods SET requires_plus_days=?, kind=? WHERE id=?",
                (default.requires_plus_days, default.kind, default.id),
            )

        if OWNER_PASSWORD_HASH and (OWNER_EMAIL or PERMANENT_PLUS_EMAILS):
            # OWNER_EMAIL removes the old ambiguity when more than one account
            # has permanent Plus. The fallback preserves existing deployments.
            owner_email = OWNER_EMAIL or sorted(PERMANENT_PLUS_EMAILS)[0]
            by_email = connection.execute(
                "SELECT id FROM users WHERE email=?",
                (owner_email,),
            ).fetchone()
            by_username = connection.execute(
                "SELECT id FROM users WHERE username=?",
                (OWNER_USERNAME,),
            ).fetchone()
            if by_email and by_username and by_email["id"] != by_username["id"]:
                raise RuntimeError("Owner email and username belong to different accounts")
            existing = by_email or by_username
            if existing:
                # The root account is controlled by the protected server
                # environment. This also makes a credential rotation effective
                # after a restart without storing plaintext anywhere. Matching
                # the username as a fallback preserves the account id, messages
                # and orders when the owner changes their email address.
                connection.execute(
                    """UPDATE users
                       SET email=?, username=?, password_hash=?, role='admin',
                           email_verified_at=COALESCE(email_verified_at, ?),
                           disabled_at=NULL
                       WHERE id=?""",
                    (owner_email, OWNER_USERNAME, OWNER_PASSWORD_HASH, now_iso, existing["id"]),
                )
            else:
                connection.execute(
                    """INSERT INTO users
                       (id, email, username, password_hash, created_at, role, email_verified_at)
                       VALUES (?, ?, ?, ?, ?, 'admin', ?)""",
                    (
                        str(uuid.uuid4()), owner_email, OWNER_USERNAME,
                        OWNER_PASSWORD_HASH, now_iso, now_iso,
                    ),
                )

        # The owner address is the admin by definition, and is treated as verified so
        # a mail outage can never lock the only administrator out.
        for owner_email in PERMANENT_PLUS_EMAILS:
            connection.execute(
                """UPDATE users
                   SET role='admin',
                       email_verified_at=COALESCE(email_verified_at, ?),
                       disabled_at=NULL
                   WHERE email=?""",
                (now_iso, owner_email),
            )
        support_chat.initialize(connection)
        account_deletion_requests.initialize(connection)


@app.on_event("startup")
def startup() -> None:
    initialize_database()
    RELEASE_DIR.mkdir(mode=0o700, parents=True, exist_ok=True)


class IntegrityEnvelope(BaseModel):
    installation_id: str = Field(min_length=16, max_length=200)
    integrity_token: str = Field(min_length=1, max_length=20000)
    request_hash: str = Field(min_length=32, max_length=256)


class EntitlementResponse(BaseModel):
    plan: str
    expires_at: str
    token: str


def decode_integrity_token(token: str) -> dict[str, Any]:
    if ALLOW_TEST_INTEGRITY and token == "local-development-only":
        return {
            "appIntegrity": {"appRecognitionVerdict": "PLAY_RECOGNIZED", "packageName": PACKAGE_NAME},
            "deviceIntegrity": {"deviceRecognitionVerdict": ["MEETS_DEVICE_INTEGRITY"]},
        }
    if not GOOGLE_CLOUD_PROJECT:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Play Integrity is not configured.")
    credentials, _ = google.auth.default(
        scopes=["https://www.googleapis.com/auth/playintegrity"]
    )
    session = AuthorizedSession(credentials)
    response = session.post(
        f"https://playintegrity.googleapis.com/v1/{PACKAGE_NAME}:decodeIntegrityToken",
        json={"integrityToken": token},
        timeout=15,
    )
    if response.status_code != 200:
        raise HTTPException(status.HTTP_403_FORBIDDEN, "Integrity token was rejected.")
    return response.json().get("tokenPayloadExternal", {})


def assert_integrity(envelope: IntegrityEnvelope) -> None:
    payload = decode_integrity_token(envelope.integrity_token)
    app_integrity = payload.get("appIntegrity", {})
    device_integrity = payload.get("deviceIntegrity", {})
    request_details = payload.get("requestDetails", {})
    if app_integrity.get("appRecognitionVerdict") != "PLAY_RECOGNIZED":
        raise HTTPException(status.HTTP_403_FORBIDDEN, "App is not recognized by Google Play.")
    if app_integrity.get("packageName", PACKAGE_NAME) != PACKAGE_NAME:
        raise HTTPException(status.HTTP_403_FORBIDDEN, "Package name mismatch.")
    verdicts = device_integrity.get("deviceRecognitionVerdict", [])
    if "MEETS_DEVICE_INTEGRITY" not in verdicts:
        raise HTTPException(status.HTTP_403_FORBIDDEN, "Device integrity requirement failed.")
    google_hash = request_details.get("requestHash")
    if google_hash is not None and not hmac.compare_digest(google_hash, envelope.request_hash):
        raise HTTPException(status.HTTP_403_FORBIDDEN, "Request hash mismatch.")


@app.get("/health")
def health() -> dict[str, Any]:
    with db() as connection:
        connection.execute("SELECT 1").fetchone()
    return {"status": "ok", "version": APP_VERSION, "time": utc_now().isoformat()}


class UserRegisterRequest(BaseModel):
    email: str = Field(min_length=5, max_length=254)
    username: str = Field(min_length=3, max_length=32)
    password: str = Field(min_length=10, max_length=128)


class UserLoginRequest(BaseModel):
    identifier: str = Field(min_length=3, max_length=254)
    password: str = Field(min_length=10, max_length=128)


class PasswordChangeRequest(BaseModel):
    current_password: str = Field(min_length=10, max_length=128)
    new_password: str = Field(min_length=10, max_length=128)


class UserAuthResponse(BaseModel):
    token: str
    user_id: str
    email: str
    username: str
    plan: str
    expires_at: int | None = None
    permanent: bool = False
    message: str
    role: str = "user"
    plus_tenure_days: int = 0
    must_change_password: bool = False


class VerificationPendingResponse(BaseModel):
    """Returned when a code has been mailed and no session exists yet."""

    status: str = "verification_required"
    email: str
    expires_in_minutes: int = VERIFICATION_CODE_TTL_MINUTES
    message: str


class EmailVerifyRequest(BaseModel):
    email: str = Field(min_length=5, max_length=254)
    code: str = Field(min_length=4, max_length=12)


class EmailResendRequest(BaseModel):
    email: str = Field(min_length=5, max_length=254)


def account_plan(connection: sqlite3.Connection, user: sqlite3.Row) -> tuple[str, int | None, bool]:
    if user["email"].lower() in PERMANENT_PLUS_EMAILS:
        return "plus", None, True
    license_row = connection.execute(
        "SELECT expires_at FROM plus_licenses WHERE id=?",
        (user["id"],),
    ).fetchone()
    if license_row:
        expires = datetime.fromisoformat(license_row["expires_at"])
        if expires > utc_now():
            return "plus", int(expires.timestamp() * 1000), False
    return "free", None, False


def plus_tenure_days(connection: sqlite3.Connection, user: sqlite3.Row) -> int:
    """
    How long this account has held Plus, in days.

    Measured from the creation of its Plus licence, not from the account's own
    creation date, so buying Plus yesterday does not unlock a method reserved for
    long-standing subscribers. A permanent-Plus owner is unrestricted.
    """
    if user["email"].lower() in PERMANENT_PLUS_EMAILS:
        return 10_000
    row = connection.execute(
        "SELECT created_at FROM plus_licenses WHERE id=?",
        (user["id"],),
    ).fetchone()
    if not row:
        return 0
    try:
        created = datetime.fromisoformat(row["created_at"])
    except (TypeError, ValueError):
        return 0
    return max(0, (utc_now() - created).days)


def user_auth_response(
    connection: sqlite3.Connection,
    user: sqlite3.Row,
    message: str,
) -> UserAuthResponse:
    plan, expires_at, permanent = account_plan(connection, user)
    token_expiry = utc_now() + timedelta(days=AUTH_SESSION_DAYS)
    token = sign_token(
        {
            "sub": user["id"],
            "kind": "account",
            "email": user["email"],
            "sv": int(user_column(user, "session_version") or 0),
            "exp": int(token_expiry.timestamp()),
        }
    )
    return UserAuthResponse(
        token=token,
        user_id=user["id"],
        email=user["email"],
        username=user["username"],
        plan=plan,
        expires_at=expires_at,
        permanent=permanent,
        message=message,
        role=user_role(user),
        plus_tenure_days=plus_tenure_days(connection, user),
        must_change_password=bool(user_column(user, "must_change_password")),
    )


def user_role(user: sqlite3.Row) -> str:
    """Reads the role defensively: an older database may predate the column."""
    try:
        return (user["role"] or "user").strip().lower()
    except (IndexError, KeyError):
        return "user"


def user_column(user: sqlite3.Row, column: str) -> Any:
    try:
        return user[column]
    except (IndexError, KeyError):
        return None


def generate_verification_code() -> str:
    """Six digits, uniformly drawn, leading zeros allowed."""
    return f"{secrets.randbelow(1_000_000):06d}"


def hash_verification_code(email: str, code: str) -> str:
    """
    Binds the code to the address it was issued for.

    Hashing means a database copy does not hand out live codes, and including the
    email means a code mailed to one address cannot be replayed against another.
    """
    return hmac.new(TOKEN_KEY, f"{email}:{code}".encode(), hashlib.sha256).hexdigest()


def issue_verification_code(connection: sqlite3.Connection, email: str, purpose: str) -> str:
    now = utc_now()
    existing = connection.execute(
        "SELECT created_at FROM email_verifications WHERE email=?", (email,)
    ).fetchone()
    if existing:
        try:
            created = datetime.fromisoformat(existing["created_at"])
        except (TypeError, ValueError):
            created = now - timedelta(seconds=VERIFICATION_RESEND_SECONDS)
        waited = (now - created).total_seconds()
        if waited < VERIFICATION_RESEND_SECONDS:
            raise HTTPException(
                status.HTTP_429_TOO_MANY_REQUESTS,
                f"A code was already sent. Try again in {int(VERIFICATION_RESEND_SECONDS - waited)} seconds.",
            )

    code = generate_verification_code()
    expires = now + timedelta(minutes=VERIFICATION_CODE_TTL_MINUTES)
    connection.execute(
        """INSERT INTO email_verifications
           (email, code_hash, purpose, expires_at, attempts, created_at)
           VALUES (?, ?, ?, ?, 0, ?)
           ON CONFLICT(email) DO UPDATE SET
             code_hash=excluded.code_hash,
             purpose=excluded.purpose,
             expires_at=excluded.expires_at,
             attempts=0,
             created_at=excluded.created_at""",
        (email, hash_verification_code(email, code), purpose, expires.isoformat(), now.isoformat()),
    )
    return code


def deliver_verification_code(email: str, code: str) -> None:
    """Sends the code, converting mail problems into a client-visible 503."""
    try:
        mailer.send_verification_code(email, code)
    except mailer.MailNotConfigured:
        raise HTTPException(
            status.HTTP_503_SERVICE_UNAVAILABLE,
            "Email delivery is not configured yet. Contact support to activate your account.",
        )
    except mailer.MailSendFailed:
        raise HTTPException(
            status.HTTP_503_SERVICE_UNAVAILABLE,
            "The verification email could not be sent. Try again in a few minutes.",
        )


def consume_verification_code(connection: sqlite3.Connection, email: str, code: str) -> None:
    """Validates a code and deletes it. Raises on every failure path."""
    row = connection.execute(
        "SELECT * FROM email_verifications WHERE email=?", (email,)
    ).fetchone()
    if not row:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "Request a new code.")
    if datetime.fromisoformat(row["expires_at"]) <= utc_now():
        connection.execute("DELETE FROM email_verifications WHERE email=?", (email,))
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "The code has expired. Request a new one.")
    if int(row["attempts"]) >= VERIFICATION_MAX_ATTEMPTS:
        connection.execute("DELETE FROM email_verifications WHERE email=?", (email,))
        raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "Too many attempts. Request a new code.")

    supplied = hash_verification_code(email, code.strip())
    if not hmac.compare_digest(supplied, row["code_hash"]):
        connection.execute(
            "UPDATE email_verifications SET attempts=attempts+1 WHERE email=?", (email,)
        )
        remaining = VERIFICATION_MAX_ATTEMPTS - int(row["attempts"]) - 1
        raise HTTPException(
            status.HTTP_400_BAD_REQUEST,
            f"The code is incorrect. {max(0, remaining)} attempts remain.",
        )
    connection.execute("DELETE FROM email_verifications WHERE email=?", (email,))


@app.post(
    "/v1/auth/register",
    response_model=UserAuthResponse | VerificationPendingResponse,
)
def register_user(
    request: UserRegisterRequest,
) -> UserAuthResponse | VerificationPendingResponse:
    """
    Creates an account. Production defaults to email confirmation; a temporary,
    explicit server-side switch can activate new accounts immediately while mail
    delivery is unavailable.
    """
    email = normalize_email(request.email)
    username = normalize_username(request.username)
    validate_account_password(request.password)
    register_key = auth_rate_limit.identity_key(TOKEN_KEY, "register", email)
    with db() as connection:
        wait_seconds = auth_rate_limit.check(connection, "register", register_key, 3, 3600)
        if wait_seconds:
            raise HTTPException(
                status.HTTP_429_TOO_MANY_REQUESTS,
                "Too many registration requests. Try again later.",
                headers={"Retry-After": str(wait_seconds)},
            )
        auth_rate_limit.record(connection, "register", register_key, 3600)
    if email in PERMANENT_PLUS_EMAILS:
        raise HTTPException(status.HTTP_409_CONFLICT, "This account already exists. Sign in instead.")
    now = utc_now().isoformat()
    user_id = str(uuid.uuid4())
    with db() as connection:
        duplicate = connection.execute(
            "SELECT * FROM users WHERE email=? OR username=?",
            (email, username),
        ).fetchone()
        if duplicate:
            # An abandoned, still-unverified signup for this address is replaced
            # rather than rejected, so a typo in the password does not permanently
            # block the address. A verified account is always a conflict.
            unverified_same_email = (
                duplicate["email"] == email and not user_column(duplicate, "email_verified_at")
            )
            if not unverified_same_email:
                raise HTTPException(status.HTTP_409_CONFLICT, "Email or username is already registered.")
            connection.execute(
                """UPDATE users
                   SET username=?, password_hash=?, created_at=?, email_verified_at=?
                   WHERE id=?""",
                (
                    username,
                    hash_password(request.password),
                    now,
                    None if REQUIRE_EMAIL_VERIFICATION else now,
                    duplicate["id"],
                ),
            )
        else:
            connection.execute(
                """INSERT INTO users
                   (id, email, username, password_hash, created_at, role, email_verified_at)
                   VALUES (?, ?, ?, ?, ?, 'user', ?)""",
                (
                    user_id,
                    email,
                    username,
                    hash_password(request.password),
                    now,
                    None if REQUIRE_EMAIL_VERIFICATION else now,
                ),
            )

        if not REQUIRE_EMAIL_VERIFICATION:
            connection.execute("DELETE FROM email_verifications WHERE email=?", (email,))
            user = connection.execute("SELECT * FROM users WHERE email=?", (email,)).fetchone()
            return user_auth_response(connection, user, "Account created and signed in successfully.")

        code = issue_verification_code(connection, email, "register")

    deliver_verification_code(email, code)
    return VerificationPendingResponse(
        email=email,
        message="Enter the code sent to your email address to finish creating the account.",
    )


@app.post("/v1/auth/verify-email", response_model=UserAuthResponse)
def verify_email(request: EmailVerifyRequest) -> UserAuthResponse:
    email = normalize_email(request.email)
    with db() as connection:
        user = connection.execute("SELECT * FROM users WHERE email=?", (email,)).fetchone()
        if not user:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "No account is registered with this email.")
        consume_verification_code(connection, email, request.code)
        now = utc_now().isoformat()
        connection.execute(
            "UPDATE users SET email_verified_at=COALESCE(email_verified_at, ?), last_login_at=? WHERE id=?",
            (now, now, user["id"]),
        )
        user = connection.execute("SELECT * FROM users WHERE id=?", (user["id"],)).fetchone()
        return user_auth_response(connection, user, "Your email address is confirmed and the account is active.")


@app.post("/v1/auth/resend-code", response_model=VerificationPendingResponse)
def resend_verification_code(request: EmailResendRequest) -> VerificationPendingResponse:
    email = normalize_email(request.email)
    with db() as connection:
        user = connection.execute("SELECT * FROM users WHERE email=?", (email,)).fetchone()
        # The same answer is given whether or not the address exists, so this
        # endpoint cannot be used to enumerate registered addresses.
        if not user or user_column(user, "email_verified_at"):
            return VerificationPendingResponse(
                email=email,
                message="If this address needs confirmation, a code has been sent to it.",
            )
        code = issue_verification_code(connection, email, "register")

    deliver_verification_code(email, code)
    return VerificationPendingResponse(
        email=email,
        message="If this address needs confirmation, a code has been sent to it.",
    )


@app.post("/v1/auth/login", response_model=UserAuthResponse)
def login_user(request: UserLoginRequest) -> UserAuthResponse:
    identifier = request.identifier.strip().lower()
    validate_account_password(request.password)
    login_key = auth_rate_limit.identity_key(TOKEN_KEY, "login", identifier)
    with db() as connection:
        wait_seconds = auth_rate_limit.check(connection, "login", login_key, 5, 900)
        if wait_seconds:
            raise HTTPException(
                status.HTTP_429_TOO_MANY_REQUESTS,
                "Too many sign-in attempts. Try again later.",
                headers={"Retry-After": str(wait_seconds)},
            )
        user = connection.execute(
            "SELECT * FROM users WHERE email=? OR username=?",
            (identifier, identifier),
        ).fetchone()
        if not user or not verify_password(request.password, user["password_hash"]):
            auth_rate_limit.record(connection, "login", login_key, 900)
            connection.commit()
            raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Email/username or password is incorrect.")
        auth_rate_limit.clear(connection, "login", login_key)
        if user_column(user, "disabled_at"):
            raise HTTPException(status.HTTP_403_FORBIDDEN, "This account is suspended. Contact support.")
        if not user_column(user, "email_verified_at"):
            # 412 rather than 403 so a client can tell "confirm your address" apart
            # from "this account is suspended" without parsing the message.
            raise HTTPException(
                status.HTTP_412_PRECONDITION_FAILED,
                "Confirm your email address first. Request a new code from the sign-in page.",
            )
        temporary_expiry = user_column(user, "temporary_password_expires_at")
        if user_column(user, "must_change_password") and temporary_expiry:
            try:
                expired = datetime.fromisoformat(temporary_expiry) <= utc_now()
            except (TypeError, ValueError):
                expired = True
            if expired:
                raise HTTPException(
                    status.HTTP_401_UNAUTHORIZED,
                    "The temporary password has expired. Contact support for a new one.",
                )
        connection.execute(
            "UPDATE users SET last_login_at=? WHERE id=?",
            (utc_now().isoformat(), user["id"]),
        )
        return user_auth_response(connection, user, "Signed in successfully.")


def optional_account(authorization: str = Header(default="")) -> dict[str, Any] | None:
    if not authorization:
        return None
    if not authorization.startswith("Bearer "):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Bearer account token required.")
    claims = verify_token(authorization.removeprefix("Bearer ").strip())
    if claims.get("kind") != "account":
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Account sign-in required.")
    return claims


def require_account(authorization: str = Header(default="")) -> dict[str, Any]:
    claims = optional_account(authorization)
    if not claims:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Sign in to continue.")
    return claims


def load_account(connection: sqlite3.Connection, claims: dict[str, Any]) -> sqlite3.Row:
    """
    Resolves a token to a live row, re-checking the account's current state.

    A token stays valid for 30 days, so suspension has to be enforced here rather
    than at sign-in only.
    """
    user = connection.execute("SELECT * FROM users WHERE id=?", (claims["sub"],)).fetchone()
    if not user:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "This account no longer exists.")
    if user_column(user, "disabled_at"):
        raise HTTPException(status.HTTP_403_FORBIDDEN, "This account is suspended.")
    if int(claims.get("sv", 0)) != int(user_column(user, "session_version") or 0):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "This account session is no longer valid.")
    return user


class TelegramLinkStatus(BaseModel):
    linked: bool
    telegram_id: int | None = None
    telegram_username: str = ""
    linked_at: str | None = None


class TelegramLinkCode(BaseModel):
    code: str
    expires_at: str


class TelegramLinkRequest(BaseModel):
    code: str = Field(min_length=8, max_length=32)
    telegram_id: int
    username: str = Field(default="", max_length=64)
    first_name: str = Field(default="", max_length=64)


class TelegramLinkedAccount(BaseModel):
    user_id: str
    email: str
    username: str
    role: str
    plan: str
    plus_expires_at: str | None


def telegram_code_hash(code: str) -> str:
    return hmac.new(TOKEN_KEY, f"telegram-link:{code}".encode(), hashlib.sha256).hexdigest()


def require_telegram_bot(x_moongate_bot_key: str = Header(default="")) -> None:
    if not TELEGRAM_BOT_SERVICE_KEY or not hmac.compare_digest(
        x_moongate_bot_key, TELEGRAM_BOT_SERVICE_KEY
    ):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Telegram bot authentication required.")


def linked_account_response(connection: sqlite3.Connection, user: sqlite3.Row) -> TelegramLinkedAccount:
    plan, expires_at, _ = account_plan(connection, user)
    return TelegramLinkedAccount(
        user_id=user["id"],
        email=user["email"],
        username=user["username"],
        role=user_role(user),
        plan=plan,
        plus_expires_at=(
            datetime.fromtimestamp(expires_at / 1000, timezone.utc).isoformat() if expires_at else None
        ),
    )


@app.get("/v1/account/telegram-link", response_model=TelegramLinkStatus)
def telegram_link_status(claims: dict[str, Any] = Depends(require_account)) -> TelegramLinkStatus:
    with db() as connection:
        user = load_account(connection, claims)
        row = connection.execute(
            "SELECT * FROM telegram_account_links WHERE user_id=?", (user["id"],)
        ).fetchone()
        if not row:
            return TelegramLinkStatus(linked=False)
        return TelegramLinkStatus(
            linked=True,
            telegram_id=int(row["telegram_id"]),
            telegram_username=row["telegram_username"],
            linked_at=row["linked_at"],
        )


@app.post("/v1/account/telegram-link/code", response_model=TelegramLinkCode)
def create_telegram_link_code(
    claims: dict[str, Any] = Depends(require_account),
) -> TelegramLinkCode:
    code = secrets.token_urlsafe(9).replace("-", "").replace("_", "")[:12].upper()
    now = utc_now()
    expires = now + timedelta(minutes=TELEGRAM_LINK_TTL_MINUTES)
    with db() as connection:
        user = load_account(connection, claims)
        connection.execute(
            "DELETE FROM telegram_link_codes WHERE expires_at<=?", (now.isoformat(),)
        )
        connection.execute(
            """INSERT INTO telegram_link_codes (user_id, code_hash, expires_at, created_at)
               VALUES (?, ?, ?, ?)
               ON CONFLICT(user_id) DO UPDATE SET code_hash=excluded.code_hash,
                 expires_at=excluded.expires_at, created_at=excluded.created_at""",
            (user["id"], telegram_code_hash(code), expires.isoformat(), now.isoformat()),
        )
    return TelegramLinkCode(code=code, expires_at=expires.isoformat())


@app.delete("/v1/account/telegram-link", status_code=status.HTTP_204_NO_CONTENT)
def unlink_telegram_account(
    claims: dict[str, Any] = Depends(require_account),
) -> Response:
    with db() as connection:
        user = load_account(connection, claims)
        connection.execute("DELETE FROM telegram_account_links WHERE user_id=?", (user["id"],))
        connection.execute("DELETE FROM telegram_link_codes WHERE user_id=?", (user["id"],))
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@app.post(
    "/v1/integrations/telegram/link",
    response_model=TelegramLinkedAccount,
    dependencies=[Depends(require_telegram_bot)],
)
def link_telegram_account(request: TelegramLinkRequest) -> TelegramLinkedAccount:
    now = utc_now()
    with db() as connection:
        row = connection.execute(
            "SELECT * FROM telegram_link_codes WHERE code_hash=?",
            (telegram_code_hash(request.code.strip().upper()),),
        ).fetchone()
        if not row or datetime.fromisoformat(row["expires_at"]) <= now:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "The link code is invalid or expired.")
        user = connection.execute("SELECT * FROM users WHERE id=?", (row["user_id"],)).fetchone()
        if not user or user_column(user, "disabled_at"):
            raise HTTPException(status.HTTP_403_FORBIDDEN, "This account cannot be linked.")
        connection.execute("DELETE FROM telegram_account_links WHERE telegram_id=?", (request.telegram_id,))
        connection.execute(
            """INSERT INTO telegram_account_links
               (user_id, telegram_id, telegram_username, telegram_first_name, linked_at)
               VALUES (?, ?, ?, ?, ?)
               ON CONFLICT(user_id) DO UPDATE SET telegram_id=excluded.telegram_id,
                 telegram_username=excluded.telegram_username,
                 telegram_first_name=excluded.telegram_first_name,
                 linked_at=excluded.linked_at""",
            (user["id"], request.telegram_id, request.username, request.first_name, now.isoformat()),
        )
        connection.execute("DELETE FROM telegram_link_codes WHERE user_id=?", (user["id"],))
        return linked_account_response(connection, user)


@app.get(
    "/v1/integrations/telegram/users/{telegram_id}",
    response_model=TelegramLinkedAccount,
    dependencies=[Depends(require_telegram_bot)],
)
def telegram_linked_account(telegram_id: int) -> TelegramLinkedAccount:
    with db() as connection:
        user = connection.execute(
            """SELECT u.* FROM users u JOIN telegram_account_links l ON l.user_id=u.id
               WHERE l.telegram_id=?""",
            (telegram_id,),
        ).fetchone()
        if not user:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "This Telegram user is not linked.")
        if user_column(user, "disabled_at"):
            raise HTTPException(status.HTTP_403_FORBIDDEN, "This account is suspended.")
        return linked_account_response(connection, user)


class AccountServerUpsert(BaseModel):
    details: dict[str, Any]


class AccountServerRecord(BaseModel):
    client_id: str
    details: dict[str, Any]
    updated_at: str


class AccountServerSnapshot(BaseModel):
    servers: list[AccountServerRecord]
    deleted_ids: list[str]


def normalized_client_server_id(value: str) -> str:
    server_id = value.strip().lower()
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]{0,63}", server_id):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Invalid server identifier.")
    return server_id


def validated_account_server_details(client_id: str, details: dict[str, Any]) -> dict[str, Any]:
    normalized = dict(details)
    normalized["id"] = client_id
    if len(canonical_json(normalized)) > 64 * 1024:
        raise HTTPException(status.HTTP_413_REQUEST_ENTITY_TOO_LARGE, "Server record is too large.")
    return normalized


@app.get("/v1/account/server-sync", response_model=AccountServerSnapshot)
def account_server_snapshot(
    claims: dict[str, Any] = Depends(require_account),
) -> AccountServerSnapshot:
    with db() as connection:
        user = load_account(connection, claims)
        rows = connection.execute(
            """SELECT client_id, encrypted_details, updated_at, deleted_at
               FROM account_servers WHERE user_id=? ORDER BY updated_at ASC""",
            (user["id"],),
        ).fetchall()
        servers = [
            AccountServerRecord(
                client_id=row["client_id"],
                details=decrypt_json(row["encrypted_details"]),
                updated_at=row["updated_at"],
            )
            for row in rows
            if not row["deleted_at"] and row["encrypted_details"]
        ]
        deleted_ids = [row["client_id"] for row in rows if row["deleted_at"]]
        return AccountServerSnapshot(servers=servers, deleted_ids=deleted_ids)


@app.put("/v1/account/servers/{client_id}", response_model=AccountServerRecord)
def upsert_account_server(
    client_id: str,
    request: AccountServerUpsert,
    claims: dict[str, Any] = Depends(require_account),
) -> AccountServerRecord:
    server_id = normalized_client_server_id(client_id)
    details = validated_account_server_details(server_id, request.details)
    now = utc_now().isoformat()
    with db() as connection:
        user = load_account(connection, claims)
        existing = connection.execute(
            "SELECT deleted_at FROM account_servers WHERE user_id=? AND client_id=?",
            (user["id"], server_id),
        ).fetchone()
        if existing and existing["deleted_at"]:
            raise HTTPException(status.HTTP_409_CONFLICT, "This server was deleted from the account.")
        if not existing:
            active_count = connection.execute(
                "SELECT COUNT(*) FROM account_servers WHERE user_id=? AND deleted_at IS NULL",
                (user["id"],),
            ).fetchone()[0]
            if active_count >= 100:
                raise HTTPException(status.HTTP_409_CONFLICT, "The account server limit was reached.")
        encrypted = encrypt_json(details)
        connection.execute(
            """INSERT INTO account_servers
               (user_id, client_id, encrypted_details, updated_at, deleted_at)
               VALUES (?, ?, ?, ?, NULL)
               ON CONFLICT(user_id, client_id) DO UPDATE SET
                 encrypted_details=excluded.encrypted_details,
                 updated_at=excluded.updated_at
               WHERE account_servers.deleted_at IS NULL""",
            (user["id"], server_id, encrypted, now),
        )
    return AccountServerRecord(client_id=server_id, details=details, updated_at=now)


@app.delete("/v1/account/servers/{client_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_account_server(
    client_id: str,
    claims: dict[str, Any] = Depends(require_account),
) -> Response:
    server_id = normalized_client_server_id(client_id)
    now = utc_now().isoformat()
    with db() as connection:
        user = load_account(connection, claims)
        connection.execute(
            """INSERT INTO account_servers
               (user_id, client_id, encrypted_details, updated_at, deleted_at)
               VALUES (?, ?, NULL, ?, ?)
               ON CONFLICT(user_id, client_id) DO UPDATE SET
                 encrypted_details=NULL,
                 updated_at=excluded.updated_at,
                 deleted_at=excluded.deleted_at""",
            (user["id"], server_id, now, now),
        )
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@app.post("/v1/account/change-password", response_model=UserAuthResponse)
def change_account_password(
    request: PasswordChangeRequest,
    claims: dict[str, Any] = Depends(require_account),
) -> UserAuthResponse:
    validate_account_password(request.current_password)
    validate_account_password(request.new_password)
    if hmac.compare_digest(request.current_password, request.new_password):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Choose a different new password.")

    with db() as connection:
        user = load_account(connection, claims)
        if not verify_password(request.current_password, user["password_hash"]):
            raise HTTPException(status.HTTP_400_BAD_REQUEST, "The current password is incorrect.")
        connection.execute(
            """UPDATE users
               SET password_hash=?, must_change_password=0,
                   temporary_password_expires_at=NULL, session_version=session_version+1
               WHERE id=?""",
            (hash_password(request.new_password), user["id"]),
        )
        user = connection.execute("SELECT * FROM users WHERE id=?", (user["id"],)).fetchone()
        return user_auth_response(connection, user, "Password changed successfully.")


def require_admin(claims: dict[str, Any] = Depends(require_account)) -> dict[str, Any]:
    """
    Admin gate. The role is read from the database on every call, never from the
    token, so removing an admin takes effect immediately instead of when their
    token expires.
    """
    with db() as connection:
        user = load_account(connection, claims)
        if user_role(user) != "admin":
            raise HTTPException(status.HTTP_403_FORBIDDEN, "Administrator access required.")
        return {"sub": user["id"], "email": user["email"], "username": user["username"]}


app.include_router(support_chat.router(db, require_account, require_admin, load_account))
app.include_router(account_deletion_requests.router(db, require_account, require_admin, load_account))


@app.get(
    "/.well-known/acme-challenge/{token}",
    response_class=PlainTextResponse,
    include_in_schema=False,
)
def acme_challenge(token: str) -> str:
    if not token or any(character not in "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-" for character in token):
        raise HTTPException(status.HTTP_404_NOT_FOUND)
    challenge = (ACME_WEBROOT / ".well-known" / "acme-challenge" / token).resolve()
    if ACME_WEBROOT not in challenge.parents or not challenge.is_file():
        raise HTTPException(status.HTTP_404_NOT_FOUND)
    return challenge.read_text(encoding="ascii").strip()


@app.post("/v1/installations/claim-free", response_model=EntitlementResponse)
def claim_free(envelope: IntegrityEnvelope) -> EntitlementResponse:
    assert_integrity(envelope)
    hashed = device_hash(envelope.installation_id)
    now = utc_now()
    expires = now + timedelta(days=FREE_VALIDITY_DAYS)
    with db() as connection:
        row = connection.execute(
            "SELECT * FROM installations WHERE device_hash = ?", (hashed,)
        ).fetchone()
        if row and row["free_claimed_at"]:
            raise HTTPException(status.HTTP_409_CONFLICT, "Free plan was already claimed on this device.")
        installation_id = row["id"] if row else str(uuid.uuid4())
        if row:
            connection.execute(
                "UPDATE installations SET free_claimed_at=?, free_expires_at=? WHERE id=?",
                (now.isoformat(), expires.isoformat(), installation_id),
            )
        else:
            connection.execute(
                """INSERT INTO installations
                   (id, device_hash, created_at, free_claimed_at, free_expires_at)
                   VALUES (?, ?, ?, ?, ?)""",
                (installation_id, hashed, now.isoformat(), now.isoformat(), expires.isoformat()),
            )
    token = sign_token(
        {"sub": installation_id, "plan": "free", "exp": int(expires.timestamp())}
    )
    return EntitlementResponse(plan="free", expires_at=expires.isoformat(), token=token)


def entitlement(authorization: str = Header(default="")) -> dict[str, Any]:
    if not authorization.startswith("Bearer "):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Bearer entitlement required.")
    return verify_token(authorization.removeprefix("Bearer ").strip())


class ServerCreate(BaseModel):
    display_name: str = Field(default="", max_length=80)
    host: str = Field(min_length=1, max_length=255)
    panel_type: str = Field(min_length=1, max_length=40)
    details: dict[str, Any]


@app.get("/v1/servers")
def list_servers(claims: dict[str, Any] = Depends(entitlement)) -> list[dict[str, Any]]:
    with db() as connection:
        rows = connection.execute(
            """SELECT id, display_name, host, panel_type, created_at, updated_at
               FROM managed_servers WHERE installation_id=? ORDER BY created_at DESC""",
            (claims["sub"],),
        ).fetchall()
    return [dict(row) for row in rows]


@app.post("/v1/servers", status_code=status.HTTP_201_CREATED)
def create_server(
    request: ServerCreate,
    claims: dict[str, Any] = Depends(entitlement),
) -> dict[str, Any]:
    if claims["plan"] == "free":
        with db() as connection:
            count = connection.execute(
                "SELECT COUNT(*) FROM managed_servers WHERE installation_id=?",
                (claims["sub"],),
            ).fetchone()[0]
            if count >= 1:
                raise HTTPException(status.HTTP_403_FORBIDDEN, "Free plan allows one server.")
            if request.panel_type.lower() != "marzban":
                raise HTTPException(status.HTTP_403_FORBIDDEN, "Free plan supports Marzban only.")
    server_id = str(uuid.uuid4())
    now = utc_now().isoformat()
    with db() as connection:
        connection.execute(
            """INSERT INTO managed_servers
               (id, installation_id, display_name, host, panel_type, encrypted_details,
                created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
            (
                server_id,
                claims["sub"],
                request.display_name.strip(),
                request.host.strip(),
                request.panel_type.strip(),
                encrypt_json(request.details),
                now,
                now,
            ),
        )
    return {"id": server_id, "created_at": now}


@app.get("/v1/servers/{server_id}/credentials")
def server_credentials(
    server_id: str,
    claims: dict[str, Any] = Depends(entitlement),
) -> dict[str, Any]:
    if claims["plan"] != "plus":
        raise HTTPException(status.HTTP_403_FORBIDDEN, "Credentials are released after Plus activation.")
    with db() as connection:
        row = connection.execute(
            """SELECT encrypted_details FROM managed_servers
               WHERE id=? AND installation_id=?""",
            (server_id, claims["sub"]),
        ).fetchone()
    if not row:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Server not found.")
    return decrypt_json(row["encrypted_details"])


class PurchaseOrderCreate(BaseModel):
    product: str
    email: str = Field(min_length=5, max_length=254)
    note: str = Field(default="", max_length=500)
    sku: str | None = Field(default=None, min_length=2, max_length=64)
    domain_name: str | None = Field(default=None, min_length=3, max_length=127)


class ServerPlanResponse(BaseModel):
    sku: str
    provider: str
    name: str
    cpu: int
    memory_gb: float
    disk_gb: int
    traffic: str
    locations: list[str]
    recommended_for_iran: bool
    provider_usd_price: float
    service_fee_usd: float
    usd_price: float


class DomainQuoteResponse(BaseModel):
    domain_name: str
    currency: str
    provider_usd_price: float
    service_fee_usd: float
    usd_price: float
    renewal_usd_price: float


class PurchaseOrderResponse(BaseModel):
    id: str
    product: str
    usd_price: float
    ton_usd: float
    amount_ton: float
    amount_nano_ton: int
    wallet: str
    memo: str
    status: str
    expires_at: str


# Provider plan prices are kept on the server so a modified Android client cannot
# submit a cheaper value. Values below match the provider catalogue captured on
# 2026-08-11. The public
# catalogue and every order apply the same 20 percent service margin. A wallet's
# blockchain fee is charged by the wallet on top of the exact order amount.
SERVER_PLAN_BASE_PRICES: tuple[dict[str, Any], ...] = (
    {"sku": "provm-p1", "provider": "ProVM", "name": "P1", "cpu": 1, "memory_gb": 1, "disk_gb": 20, "traffic": "Free", "locations": ["Germany", "France", "United Kingdom", "Poland", "Canada"], "base_cents": 795},
    {"sku": "provm-p2", "provider": "ProVM", "name": "P2", "cpu": 1, "memory_gb": 2, "disk_gb": 30, "traffic": "Free", "locations": ["Germany", "France", "United Kingdom", "Poland", "Canada"], "base_cents": 1295},
    {"sku": "provm-p3", "provider": "ProVM", "name": "P3", "cpu": 2, "memory_gb": 4, "disk_gb": 50, "traffic": "Free", "locations": ["Germany", "France", "United Kingdom", "Poland", "Canada"], "base_cents": 1895},
    {"sku": "provm-p4", "provider": "ProVM", "name": "P4", "cpu": 4, "memory_gb": 8, "disk_gb": 64, "traffic": "Free", "locations": ["Germany", "France", "United Kingdom", "Poland", "Canada"], "base_cents": 2995},
    {"sku": "provm-p5", "provider": "ProVM", "name": "P5", "cpu": 8, "memory_gb": 16, "disk_gb": 80, "traffic": "Free", "locations": ["Germany", "France", "United Kingdom", "Poland", "Canada"], "base_cents": 5295},
    {"sku": "ovh-d2-2", "provider": "OVH", "name": "D2-2", "cpu": 1, "memory_gb": 2, "disk_gb": 25, "traffic": "Free", "locations": ["Germany - Frankfurt", "France - Gravelines", "France - Paris", "France - Roubaix", "France - Strasbourg", "United Kingdom - London", "Italy - Milan", "Poland - Warsaw", "Canada - Montreal"], "base_cents": 1460},
    {"sku": "ovh-d2-4", "provider": "OVH", "name": "D2-4", "cpu": 2, "memory_gb": 4, "disk_gb": 50, "traffic": "Free", "locations": ["Germany - Frankfurt", "France - Gravelines", "France - Paris", "France - Roubaix", "France - Strasbourg", "United Kingdom - London", "Italy - Milan", "Poland - Warsaw", "Canada - Montreal"], "base_cents": 2190},
    {"sku": "ovh-d2-8", "provider": "OVH", "name": "D2-8", "cpu": 4, "memory_gb": 8, "disk_gb": 50, "traffic": "Free", "locations": ["Germany - Frankfurt", "France - Gravelines", "France - Paris", "France - Roubaix", "France - Strasbourg", "United Kingdom - London", "Italy - Milan", "Poland - Warsaw", "Canada - Montreal"], "base_cents": 4380},
    {"sku": "vultr-vc2-1c-1gb", "provider": "Vultr", "name": "VC2-1C-1GB", "cpu": 1, "memory_gb": 1, "disk_gb": 25, "traffic": "1 TB", "locations": ["Germany - Frankfurt", "Spain - Madrid", "France - Paris", "United Kingdom - London", "United Kingdom - Manchester", "Netherlands - Amsterdam", "Poland - Warsaw", "Sweden - Stockholm", "India - Bangalore", "India - Delhi NCR", "India - Mumbai", "Japan - Osaka", "Japan - Tokyo", "South Korea - Seoul", "Singapore", "Israel - Tel Aviv", "Australia - Melbourne", "Australia - Sydney", "Brazil - Sao Paulo", "Canada - Toronto", "Chile - Santiago", "Mexico - Mexico City", "United States"], "base_cents": 804},
    {"sku": "vultr-vc2-1c-2gb", "provider": "Vultr", "name": "VC2-1C-2GB", "cpu": 1, "memory_gb": 2, "disk_gb": 55, "traffic": "2 TB", "locations": ["Germany - Frankfurt", "Spain - Madrid", "France - Paris", "United Kingdom - London", "Netherlands - Amsterdam", "Poland - Warsaw", "Sweden - Stockholm", "India", "Japan", "South Korea", "Singapore", "Israel - Tel Aviv", "Australia", "Brazil", "Canada", "United States"], "base_cents": 1512},
    {"sku": "vultr-vc2-2c-2gb", "provider": "Vultr", "name": "VC2-2C-2GB", "cpu": 2, "memory_gb": 2, "disk_gb": 65, "traffic": "3 TB", "locations": ["Germany - Frankfurt", "Spain - Madrid", "France - Paris", "United Kingdom - London", "Netherlands - Amsterdam", "Poland - Warsaw", "Sweden - Stockholm", "India", "Japan", "South Korea", "Singapore", "Israel - Tel Aviv", "Australia", "Brazil", "Canada", "United States"], "base_cents": 2268},
    {"sku": "vultr-vc2-2c-4gb", "provider": "Vultr", "name": "VC2-2C-4GB", "cpu": 2, "memory_gb": 4, "disk_gb": 80, "traffic": "3 TB", "locations": ["Germany - Frankfurt", "Spain - Madrid", "France - Paris", "United Kingdom - London", "Netherlands - Amsterdam", "Poland - Warsaw", "Sweden - Stockholm", "India", "Japan", "South Korea", "Singapore", "Israel - Tel Aviv", "Australia", "Brazil", "Canada", "United States"], "base_cents": 2916},
    {"sku": "vultr-vc2-4c-8gb", "provider": "Vultr", "name": "VC2-4C-8GB", "cpu": 4, "memory_gb": 8, "disk_gb": 160, "traffic": "4 TB", "locations": ["Germany - Frankfurt", "Spain - Madrid", "France - Paris", "United Kingdom - London", "Netherlands - Amsterdam", "Poland - Warsaw", "Sweden - Stockholm", "India", "Japan", "South Korea", "Singapore", "Israel - Tel Aviv", "Australia", "Brazil", "Canada", "United States"], "base_cents": 5940},
    {"sku": "vultr-vc2-6c-16gb", "provider": "Vultr", "name": "VC2-6C-16GB", "cpu": 6, "memory_gb": 16, "disk_gb": 320, "traffic": "5 TB", "locations": ["Germany - Frankfurt", "Spain - Madrid", "France - Paris", "United Kingdom - London", "Netherlands - Amsterdam", "Poland - Warsaw", "Sweden - Stockholm", "India", "Japan", "South Korea", "Singapore", "Israel - Tel Aviv", "Australia", "Brazil", "Canada", "United States"], "base_cents": 11880},
    {"sku": "digitalocean-s-1vcpu-512mb", "provider": "DigitalOcean", "name": "S-1VCPU-512MB-10GB", "cpu": 1, "memory_gb": 0.5, "disk_gb": 10, "traffic": "0.5 TB", "locations": ["Germany - Frankfurt", "United Kingdom - London", "Netherlands - Amsterdam", "Australia - Sydney", "India - Bangalore", "Singapore", "Canada - Toronto", "United States"], "base_cents": 728},
    {"sku": "digitalocean-s-1vcpu-1gb", "provider": "DigitalOcean", "name": "S-1VCPU-1GB", "cpu": 1, "memory_gb": 1, "disk_gb": 25, "traffic": "1 TB", "locations": ["Germany - Frankfurt", "United Kingdom - London", "Netherlands - Amsterdam", "Australia - Sydney", "India - Bangalore", "Singapore", "Canada - Toronto", "United States"], "base_cents": 965},
    {"sku": "digitalocean-s-1vcpu-1gb-amd", "provider": "DigitalOcean", "name": "S-1VCPU-1GB-AMD", "cpu": 1, "memory_gb": 1, "disk_gb": 25, "traffic": "1 TB", "locations": ["Germany - Frankfurt", "United Kingdom - London", "Netherlands - Amsterdam", "Australia - Sydney", "India - Bangalore", "Singapore", "Canada - Toronto", "United States"], "base_cents": 1125},
    {"sku": "digitalocean-s-1vcpu-1gb-intel", "provider": "DigitalOcean", "name": "S-1VCPU-1GB-INTEL", "cpu": 1, "memory_gb": 1, "disk_gb": 25, "traffic": "1 TB", "locations": ["Germany - Frankfurt", "United Kingdom - London", "Netherlands - Amsterdam", "Australia - Sydney", "India - Bangalore", "Singapore", "Canada - Toronto", "United States"], "base_cents": 1125},
    {"sku": "digitalocean-s-1vcpu-1gb-35gb-intel", "provider": "DigitalOcean", "name": "S-1VCPU-1GB-35GB-INTEL", "cpu": 1, "memory_gb": 1, "disk_gb": 35, "traffic": "1 TB", "locations": ["Germany - Frankfurt", "United Kingdom - London", "Netherlands - Amsterdam", "Australia - Sydney", "India - Bangalore", "Singapore", "Canada - Toronto", "United States"], "base_cents": 1286},
    {"sku": "digitalocean-s-1vcpu-2gb", "provider": "DigitalOcean", "name": "S-1VCPU-2GB", "cpu": 1, "memory_gb": 2, "disk_gb": 50, "traffic": "2 TB", "locations": ["Germany - Frankfurt", "United Kingdom - London", "Netherlands - Amsterdam", "Australia - Sydney", "India - Bangalore", "Singapore", "Canada - Toronto", "United States"], "base_cents": 1929},
    {"sku": "digitalocean-s-1vcpu-2gb-amd", "provider": "DigitalOcean", "name": "S-1VCPU-2GB-AMD", "cpu": 1, "memory_gb": 2, "disk_gb": 50, "traffic": "2 TB", "locations": ["Germany - Frankfurt", "United Kingdom - London", "Netherlands - Amsterdam", "Australia - Sydney", "India - Bangalore", "Singapore", "Canada - Toronto", "United States"], "base_cents": 2250},
    {"sku": "digitalocean-s-1vcpu-2gb-intel", "provider": "DigitalOcean", "name": "S-1VCPU-2GB-INTEL", "cpu": 1, "memory_gb": 2, "disk_gb": 50, "traffic": "2 TB", "locations": ["Germany - Frankfurt", "United Kingdom - London", "Netherlands - Amsterdam", "Australia - Sydney", "India - Bangalore", "Singapore", "Canada - Toronto", "United States"], "base_cents": 2250},
    {"sku": "hetzner-cx23-eu", "provider": "Hetzner", "name": "CX23 (EU)", "cpu": 2, "memory_gb": 4, "disk_gb": 40, "traffic": "20 TB", "locations": ["Germany - Falkenstein", "Germany - Nuremberg", "Finland - Helsinki", "Singapore", "United States - Ashburn", "United States - Hillsboro"], "base_cents": 1193},
    {"sku": "hetzner-cpx22-eu", "provider": "Hetzner", "name": "CPX22 (EU)", "cpu": 2, "memory_gb": 4, "disk_gb": 80, "traffic": "20 TB", "locations": ["Germany - Falkenstein", "Germany - Nuremberg", "Finland - Helsinki", "Singapore", "United States - Ashburn", "United States - Hillsboro"], "base_cents": 3975},
    {"sku": "hetzner-cpx32-eu", "provider": "Hetzner", "name": "CPX32 (EU)", "cpu": 4, "memory_gb": 8, "disk_gb": 160, "traffic": "20 TB", "locations": ["Germany - Falkenstein", "Germany - Nuremberg", "Finland - Helsinki", "Singapore", "United States - Ashburn", "United States - Hillsboro"], "base_cents": 7167},
    {"sku": "hetzner-cpx42-eu", "provider": "Hetzner", "name": "CPX42 (EU)", "cpu": 8, "memory_gb": 16, "disk_gb": 320, "traffic": "20 TB", "locations": ["Germany - Falkenstein", "Germany - Nuremberg", "Finland - Helsinki", "Singapore", "United States - Ashburn", "United States - Hillsboro"], "base_cents": 13935},
    {"sku": "scaleway-dev1-s", "provider": "Scaleway", "name": "DEV1-S", "cpu": 2, "memory_gb": 2, "disk_gb": 19, "traffic": "Free", "locations": ["France - Paris", "Netherlands - Amsterdam", "Poland - Warsaw"], "base_cents": 1696},
    {"sku": "scaleway-play2-pico", "provider": "Scaleway", "name": "PLAY2-PICO", "cpu": 1, "memory_gb": 2, "disk_gb": 10, "traffic": "Free", "locations": ["France - Paris", "Netherlands - Amsterdam", "Poland - Warsaw"], "base_cents": 2541},
    {"sku": "scaleway-dev1-m", "provider": "Scaleway", "name": "DEV1-M", "cpu": 3, "memory_gb": 4, "disk_gb": 37, "traffic": "Free", "locations": ["France - Paris", "Netherlands - Amsterdam", "Poland - Warsaw"], "base_cents": 3154},
    {"sku": "scaleway-play2-nano", "provider": "Scaleway", "name": "PLAY2-NANO", "cpu": 2, "memory_gb": 4, "disk_gb": 10, "traffic": "Free", "locations": ["France - Paris", "Netherlands - Amsterdam", "Poland - Warsaw"], "base_cents": 4264},
    {"sku": "scaleway-dev1-l", "provider": "Scaleway", "name": "DEV1-L", "cpu": 4, "memory_gb": 8, "disk_gb": 75, "traffic": "Free", "locations": ["France - Paris", "Netherlands - Amsterdam", "Poland - Warsaw"], "base_cents": 6095},
    {"sku": "gcore-g0-standard-1-2-istanbul", "provider": "Gcore", "name": "g0-standard-1-2 (Istanbul)", "cpu": 1, "memory_gb": 2, "disk_gb": 20, "traffic": "Free", "locations": ["Turkey - Istanbul"], "base_cents": 2871},
    {"sku": "gcore-g2-standard-1-2-istanbul", "provider": "Gcore", "name": "g2-standard-1-2 (Istanbul)", "cpu": 1, "memory_gb": 2, "disk_gb": 20, "traffic": "Free", "locations": ["Turkey - Istanbul"], "base_cents": 3890},
    {"sku": "gcore-g0-standard-2-4-istanbul", "provider": "Gcore", "name": "g0-standard-2-4 (Istanbul)", "cpu": 2, "memory_gb": 4, "disk_gb": 20, "traffic": "Free", "locations": ["Turkey - Istanbul"], "base_cents": 5069},
    {"sku": "gcore-g2-standard-2-4-istanbul", "provider": "Gcore", "name": "g2-standard-2-4 (Istanbul)", "cpu": 2, "memory_gb": 4, "disk_gb": 20, "traffic": "Free", "locations": ["Turkey - Istanbul"], "base_cents": 7138},
)


def customer_server_price_cents(base_cents: int) -> int:
    return (base_cents * 120 + 99) // 100


SALE_PLAN_SKUS = frozenset(plan["sku"] for plan in SERVER_PLAN_BASE_PRICES)


def find_server_plan(sku: str | None) -> dict[str, Any] | None:
    normalized = (sku or "").strip().lower()
    if normalized not in SALE_PLAN_SKUS:
        return None
    return next((plan for plan in SERVER_PLAN_BASE_PRICES if plan["sku"] == normalized), None)


@app.get("/v1/store/server-plans", response_model=list[ServerPlanResponse])
def server_plans() -> list[ServerPlanResponse]:
    recommended_locations = ("Turkey", "Istanbul", "Azerbaijan", "United Arab Emirates", "Germany", "Finland", "Poland")
    result = []
    for plan in SERVER_PLAN_BASE_PRICES:
        if plan["sku"] not in SALE_PLAN_SKUS:
            continue
        locations = list(plan["locations"])
        result.append(ServerPlanResponse(
            sku=plan["sku"], provider=plan["provider"], name=plan["name"],
            cpu=plan["cpu"], memory_gb=plan["memory_gb"], disk_gb=plan["disk_gb"],
            traffic=plan["traffic"], locations=locations,
            recommended_for_iran=any(
                marker in location for marker in recommended_locations for location in locations
            ),
            provider_usd_price=plan["base_cents"] / 100,
            service_fee_usd=(customer_server_price_cents(plan["base_cents"]) - plan["base_cents"]) / 100,
            usd_price=customer_server_price_cents(plan["base_cents"]) / 100,
        ))
    return sorted(result, key=lambda item: (not item.recommended_for_iran, item.usd_price, item.provider))


@app.get("/v1/store/domain-quotes", response_model=list[DomainQuoteResponse])
def domain_quotes_for_name(name: str) -> list[DomainQuoteResponse]:
    try:
        quotes = domain_quotes.cheapest_five(name)
    except ValueError as error:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, str(error)) from error
    except domain_quotes.DomainQuoteUnavailable as error:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, str(error)) from error
    return [DomainQuoteResponse(**quote.public()) for quote in quotes]


def ton_usd_price() -> float:
    response = requests.get(
        "https://api.coingecko.com/api/v3/simple/price",
        params={"ids": "the-open-network", "vs_currencies": "usd"},
        timeout=10,
        headers={"Accept": "application/json", "User-Agent": "MoonGate/1.0"},
    )
    response.raise_for_status()
    price = float(response.json()["the-open-network"]["usd"])
    if not 0.1 <= price <= 1000:
        raise ValueError("GRAM (Toncoin) price is outside the safety range.")
    return price


def toncenter_headers() -> dict[str, str]:
    headers = {"Accept": "application/json", "User-Agent": "MoonGate/1.0"}
    if TONCENTER_API_KEY:
        headers["X-API-Key"] = TONCENTER_API_KEY
    return headers


def toncenter_transactions() -> list[dict[str, Any]]:
    response = requests.get(
        "https://toncenter.com/api/v2/getTransactions",
        params={"address": TON_WALLET, "limit": 100, "archival": "true"},
        timeout=15,
        headers=toncenter_headers(),
    )
    response.raise_for_status()
    payload = response.json()
    if payload.get("ok") is not True or not isinstance(payload.get("result"), list):
        raise ValueError("TON Center returned an invalid transaction response.")
    return payload["result"]


def order_response(row: sqlite3.Row) -> PurchaseOrderResponse:
    return PurchaseOrderResponse(
        id=row["id"],
        product=row["product"],
        usd_price=row["usd_cents"] / 100,
        ton_usd=float(row["ton_usd"]),
        amount_ton=row["amount_nano_ton"] / 1_000_000_000,
        amount_nano_ton=row["amount_nano_ton"],
        wallet=TON_WALLET,
        memo=row["memo"],
        status=row["status"],
        expires_at=row["expires_at"],
    )


@app.post("/v1/store/orders", response_model=PurchaseOrderResponse)
def create_purchase_order(request: PurchaseOrderCreate) -> PurchaseOrderResponse:
    product = request.product.lower().strip()
    if product not in {"server", "domain"}:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Unsupported product.")
    if "@" not in request.email or "." not in request.email.rsplit("@", 1)[-1]:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Invalid email.")
    if product == "server":
        plan = find_server_plan(request.sku)
        if not plan:
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Select a valid server plan.")
        usd_cents = customer_server_price_cents(plan["base_cents"])
        stored_note = f"Server plan: {plan['provider']} {plan['name']} ({plan['sku']})\n{request.note.strip()}".strip()
    else:
        if request.sku:
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "A domain order must not include a server plan.")
        try:
            quote = domain_quotes.quote_selected(request.domain_name or "")
        except ValueError as error:
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, str(error)) from error
        except domain_quotes.DomainQuoteUnavailable as error:
            raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, str(error)) from error
        usd_cents = quote.total_cents
        stored_note = f"Domain: {quote.name}\n{request.note.strip()}".strip()
    try:
        price = ton_usd_price()
    except (requests.RequestException, KeyError, TypeError, ValueError):
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "GRAM (Toncoin) price is temporarily unavailable.")
    amount_nano = math.ceil((usd_cents / 100) / price * 1_000_000_000)
    now = utc_now()
    expires = now + timedelta(minutes=30)
    order_id = str(uuid.uuid4())
    memo = f"MOON-{secrets.token_hex(5).upper()}"
    with db() as connection:
        connection.execute(
            """INSERT INTO purchase_orders
               (id, product, email, note, usd_cents, ton_usd, amount_nano_ton,
                memo, status, created_at, expires_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'pending', ?, ?)""",
            (
                order_id, product, request.email.lower().strip(), stored_note,
                usd_cents, str(price), amount_nano, memo, now.isoformat(), expires.isoformat()
            ),
        )
        row = connection.execute(
            "SELECT * FROM purchase_orders WHERE id=?", (order_id,)
        ).fetchone()
    return order_response(row)


def find_ton_payment(amount_nano: int, memo: str) -> str | None:
    for transaction in toncenter_transactions():
        incoming = transaction.get("in_msg") or {}
        if (transaction.get("description") or {}).get("aborted") is True:
            continue
        if str(incoming.get("message", "")).strip() != memo:
            continue
        if int(incoming.get("value", 0)) < amount_nano:
            continue
        return str(transaction.get("transaction_id", {}).get("hash", "")).strip() or None
    return None


class PlusVerificationRequest(BaseModel):
    memo_tag: str = Field(min_length=4, max_length=64)
    transaction_hash: str = Field(min_length=8, max_length=256)
    license_id: str | None = Field(default=None, max_length=64)


class PlusLicenseResponse(BaseModel):
    license_id: str
    plan: str = "plus"
    active: bool = True
    expires_at: int


class PlusVerificationResponse(BaseModel):
    verified: bool
    license: PlusLicenseResponse | None = None
    message: str | None = None


def verify_exact_ton_transaction(transaction_hash: str, memo: str) -> bool:
    for transaction in toncenter_transactions():
        current_hash = str(transaction.get("transaction_id", {}).get("hash", "")).strip()
        incoming = transaction.get("in_msg") or {}
        if not hmac.compare_digest(current_hash, transaction_hash.strip()):
            continue
        if (transaction.get("description") or {}).get("aborted") is True:
            return False
        return (
            str(incoming.get("message", "")).strip() == memo.strip()
            and int(incoming.get("value", 0)) == PLUS_PRICE_NANO_TON
        )
    return False


@app.post("/v1/plus/verify", response_model=PlusVerificationResponse)
def verify_plus_payment(
    request: PlusVerificationRequest,
    account: dict[str, Any] | None = Depends(optional_account),
) -> PlusVerificationResponse:
    memo = request.memo_tag.strip().upper()
    tx_hash = request.transaction_hash.strip()
    with db() as connection:
        used = connection.execute(
            "SELECT license_id FROM plus_payments WHERE transaction_hash=? OR memo=?",
            (tx_hash, memo),
        ).fetchone()
        if used:
            raise HTTPException(status.HTTP_409_CONFLICT, "Payment was already used.")
    try:
        verified = verify_exact_ton_transaction(tx_hash, memo)
    except (requests.RequestException, KeyError, TypeError, ValueError):
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "GRAM (Toncoin) verification unavailable.")
    if not verified:
        return PlusVerificationResponse(verified=False, message="No exact 4 GRAM (Toncoin) payment was found.")

    now = utc_now()
    with db() as connection:
        current = None
        requested_license_id = account["sub"] if account else request.license_id
        if requested_license_id:
            current = connection.execute(
                "SELECT * FROM plus_licenses WHERE id=?", (requested_license_id,)
            ).fetchone()
        license_id = current["id"] if current else (requested_license_id or str(uuid.uuid4()))
        base = max(datetime.fromisoformat(current["expires_at"]), now) if current else now
        expires = base + timedelta(days=PLUS_VALIDITY_DAYS)
        if current:
            connection.execute(
                "UPDATE plus_licenses SET expires_at=?, updated_at=? WHERE id=?",
                (expires.isoformat(), now.isoformat(), license_id),
            )
        else:
            connection.execute(
                "INSERT INTO plus_licenses (id, expires_at, created_at, updated_at) VALUES (?, ?, ?, ?)",
                (license_id, expires.isoformat(), now.isoformat(), now.isoformat()),
            )
        connection.execute(
            "INSERT INTO plus_payments VALUES (?, ?, ?, ?, ?)",
            (tx_hash, memo, license_id, PLUS_PRICE_NANO_TON, now.isoformat()),
        )
    return PlusVerificationResponse(
        verified=True,
        license=PlusLicenseResponse(license_id=license_id, expires_at=int(expires.timestamp() * 1000)),
        message="Plus activated for 30 days.",
    )


@app.post("/v1/store/orders/{order_id}/verify", response_model=PurchaseOrderResponse)
def verify_purchase_order(order_id: str) -> PurchaseOrderResponse:
    with db() as connection:
        row = connection.execute(
            "SELECT * FROM purchase_orders WHERE id=?", (order_id,)
        ).fetchone()
        if not row:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "Order not found.")
        if row["status"] == "paid":
            return order_response(row)
        if datetime.fromisoformat(row["expires_at"]) <= utc_now():
            connection.execute(
                "UPDATE purchase_orders SET status='expired' WHERE id=?", (order_id,)
            )
            raise HTTPException(status.HTTP_410_GONE, "Payment quote expired.")
        try:
            transaction_hash = find_ton_payment(row["amount_nano_ton"], row["memo"])
        except (requests.RequestException, KeyError, TypeError, ValueError):
            raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "GRAM (Toncoin) verification unavailable.")
        if transaction_hash:
            duplicate = connection.execute(
                "SELECT id FROM purchase_orders WHERE transaction_hash=? AND id<>?",
                (transaction_hash, order_id),
            ).fetchone()
            if duplicate:
                raise HTTPException(status.HTTP_409_CONFLICT, "Transaction was already used.")
            connection.execute(
                """UPDATE purchase_orders
                   SET status='paid', transaction_hash=?, verified_at=?
                   WHERE id=?""",
                (transaction_hash, utc_now().isoformat(), order_id),
            )
        row = connection.execute(
            "SELECT * FROM purchase_orders WHERE id=?", (order_id,)
        ).fetchone()
    return order_response(row)


# ---------------------------------------------------------------------------
# Store: payment methods, Plus orders and manual receipts
# ---------------------------------------------------------------------------


class PaymentMethodPublic(BaseModel):
    id: str
    kind: str
    network: str
    address: str
    instructions: str
    needs_receipt: bool


class PlusOrderCreate(BaseModel):
    method_id: str = Field(min_length=2, max_length=32)


class PlusOrderResponse(BaseModel):
    id: str
    method_id: str
    kind: str
    status: str
    usd_price: float
    amount_ton: float | None = None
    amount_nano_ton: int | None = None
    wallet: str | None = None
    address: str = ""
    network: str = ""
    instructions: str = ""
    memo: str
    needs_receipt: bool
    card_last4: str | None = None
    reference: str | None = None
    admin_note: str | None = None
    created_at: str
    expires_at: str


class ReceiptSubmission(BaseModel):
    card_last4: str = Field(min_length=4, max_length=4)
    reference: str = Field(default="", max_length=64)


def method_row(connection: sqlite3.Connection, method_id: str) -> sqlite3.Row | None:
    return connection.execute(
        "SELECT * FROM payment_methods WHERE id=?", (method_id.strip().lower(),)
    ).fetchone()


def plus_order_response(row: sqlite3.Row, method: sqlite3.Row | None) -> PlusOrderResponse:
    kind = payments.method_kind(row["method_id"] or "") or "onchain"
    is_onchain = kind == "onchain"
    return PlusOrderResponse(
        id=row["id"],
        method_id=row["method_id"] or "",
        kind=kind,
        status=row["status"],
        usd_price=row["usd_cents"] / 100,
        amount_ton=row["amount_nano_ton"] / 1_000_000_000 if is_onchain else None,
        amount_nano_ton=row["amount_nano_ton"] if is_onchain else None,
        wallet=TON_WALLET if row["method_id"] == "ton" else None,
        address=(method["address"] if method else "") or "",
        network=(method["network"] if method else "") or "",
        instructions=(method["instructions"] if method else "") or "",
        memo=row["memo"],
        needs_receipt=kind == "manual",
        card_last4=user_column(row, "card_last4"),
        reference=user_column(row, "reference"),
        admin_note=user_column(row, "admin_note"),
        created_at=row["created_at"],
        expires_at=row["expires_at"],
    )


@app.get("/v1/store/payment-methods", response_model=list[PaymentMethodPublic])
def list_payment_methods(
    claims: dict[str, Any] | None = Depends(optional_account),
) -> list[PaymentMethodPublic]:
    """
    The methods this caller may actually use.

    A method restricted by Plus tenure is omitted entirely rather than shown as
    locked, so its address is never sent to an account that cannot use it.
    """
    with db() as connection:
        tenure = 0
        if claims:
            user = load_account(connection, claims)
            tenure = plus_tenure_days(connection, user)
        rows = connection.execute(
            "SELECT * FROM payment_methods ORDER BY sort_order, id"
        ).fetchall()
    result = []
    for row in rows:
        public = payments.public_method(row, plus_tenure_days=tenure)
        if public:
            result.append(PaymentMethodPublic(**public))
    return result


def grant_plus(connection: sqlite3.Connection, user_id: str, days: int = PLUS_VALIDITY_DAYS) -> datetime:
    """Extends (or starts) a Plus licence. Returns the new expiry."""
    now = utc_now()
    current = connection.execute("SELECT * FROM plus_licenses WHERE id=?", (user_id,)).fetchone()
    base = max(datetime.fromisoformat(current["expires_at"]), now) if current else now
    expires = base + timedelta(days=days)
    if current:
        connection.execute(
            "UPDATE plus_licenses SET expires_at=?, updated_at=? WHERE id=?",
            (expires.isoformat(), now.isoformat(), user_id),
        )
    else:
        connection.execute(
            "INSERT INTO plus_licenses (id, expires_at, created_at, updated_at) VALUES (?, ?, ?, ?)",
            (user_id, expires.isoformat(), now.isoformat(), now.isoformat()),
        )
    return expires


@app.post("/v1/store/plus-orders", response_model=PlusOrderResponse)
def create_plus_order(
    request: PlusOrderCreate,
    claims: dict[str, Any] = Depends(require_account),
) -> PlusOrderResponse:
    method_id = request.method_id.strip().lower()
    with db() as connection:
        user = load_account(connection, claims)
        if not user_column(user, "email_verified_at"):
            raise HTTPException(status.HTTP_403_FORBIDDEN, "Confirm your email address before ordering.")
        method = method_row(connection, method_id)
        if method is None:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "Unknown payment method.")
        # Re-running the eligibility check server-side: the list endpoint hides an
        # ineligible method, but an order must not rely on the client having obeyed.
        tenure = plus_tenure_days(connection, user)
        if payments.public_method(method, plus_tenure_days=tenure) is None:
            raise HTTPException(
                status.HTTP_403_FORBIDDEN,
                "This payment method is not available on your account.",
            )
        if method["kind"] != "onchain" and not (method["address"] or "").strip():
            raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "This payment method is not ready yet.")

        existing = connection.execute(
            """SELECT * FROM purchase_orders
               WHERE user_id=? AND product='plus' AND status IN ('pending','awaiting_review')
               ORDER BY created_at DESC LIMIT 1""",
            (user["id"],),
        ).fetchone()
        if existing and datetime.fromisoformat(existing["expires_at"]) > utc_now():
            if (existing["method_id"] or "") == method_id:
                return plus_order_response(existing, method)
            raise HTTPException(
                status.HTTP_409_CONFLICT,
                "An open order already exists. Complete it or wait for it to expire.",
            )

        usd_cents = PLUS_PRICE_USD_CENTS
        amount_nano = 0
        ton_usd = "0"
        if method["kind"] == "onchain":
            try:
                price = ton_usd_price()
            except (requests.RequestException, KeyError, TypeError, ValueError):
                raise HTTPException(
                    status.HTTP_503_SERVICE_UNAVAILABLE,
                    "The crypto rate is temporarily unavailable.",
                )
            ton_usd = str(price)
            amount_nano = (
                PLUS_PRICE_NANO_TON
                if method_id == "ton"
                else math.ceil((usd_cents / 100) / price * 1_000_000_000)
            )
            if method_id == "ton":
                # Plus is priced at exactly 4 TON across the Android app and the
                # public pricing page. Store its live USD equivalent for honest
                # receipts and revenue statistics instead of the old $1.99 label.
                usd_cents = math.ceil((PLUS_PRICE_NANO_TON / 1_000_000_000) * price * 100)

        now = utc_now()
        # Manual review needs a human, so a card order stays open far longer than a
        # rate-quoted crypto order.
        window = timedelta(days=2) if method["kind"] == "manual" else timedelta(minutes=45)
        order_id = str(uuid.uuid4())
        memo = f"MOON-{secrets.token_hex(5).upper()}"
        connection.execute(
            """INSERT INTO purchase_orders
               (id, product, email, note, usd_cents, ton_usd, amount_nano_ton, memo,
                status, created_at, expires_at, user_id, method_id)
               VALUES (?, 'plus', ?, '', ?, ?, ?, ?, 'pending', ?, ?, ?, ?)""",
            (
                order_id, user["email"], usd_cents, ton_usd, amount_nano, memo,
                now.isoformat(), (now + window).isoformat(), user["id"], method_id,
            ),
        )
        row = connection.execute("SELECT * FROM purchase_orders WHERE id=?", (order_id,)).fetchone()
        return plus_order_response(row, method)


@app.get("/v1/store/orders/mine", response_model=list[PlusOrderResponse])
def my_orders(claims: dict[str, Any] = Depends(require_account)) -> list[PlusOrderResponse]:
    with db() as connection:
        user = load_account(connection, claims)
        rows = connection.execute(
            "SELECT * FROM purchase_orders WHERE user_id=? ORDER BY created_at DESC LIMIT 50",
            (user["id"],),
        ).fetchall()
        methods = {
            row["id"]: row
            for row in connection.execute("SELECT * FROM payment_methods").fetchall()
        }
    return [plus_order_response(row, methods.get(row["method_id"] or "")) for row in rows]


@app.post("/v1/store/orders/{order_id}/receipt", response_model=PlusOrderResponse)
def submit_receipt(
    order_id: str,
    request: ReceiptSubmission,
    claims: dict[str, Any] = Depends(require_account),
) -> PlusOrderResponse:
    """
    Card-to-card confirmation: the buyer sends the last four digits of the card
    they paid from, plus the bank's tracking reference if they have it. Only four
    digits are accepted and stored; a full card number is never requested.
    """
    last4 = request.card_last4.strip()
    if not last4.isdigit():
        raise HTTPException(
            status.HTTP_422_UNPROCESSABLE_ENTITY,
            "Enter the last four digits of your card.",
        )
    reference = re.sub(r"[^A-Za-z0-9-]", "", request.reference.strip())[:64]

    with db() as connection:
        user = load_account(connection, claims)
        row = connection.execute(
            "SELECT * FROM purchase_orders WHERE id=? AND user_id=?", (order_id, user["id"])
        ).fetchone()
        if not row:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "Order not found.")
        if payments.method_kind(row["method_id"] or "") != "manual":
            raise HTTPException(status.HTTP_409_CONFLICT, "This order is confirmed automatically.")
        if row["status"] not in {"pending", "awaiting_review"}:
            raise HTTPException(status.HTTP_409_CONFLICT, "This order is already closed.")
        connection.execute(
            """UPDATE purchase_orders
               SET card_last4=?, reference=?, status='awaiting_review'
               WHERE id=?""",
            (last4, reference, order_id),
        )
        row = connection.execute("SELECT * FROM purchase_orders WHERE id=?", (order_id,)).fetchone()
        method = method_row(connection, row["method_id"] or "")
        return plus_order_response(row, method)


@app.post("/v1/store/plus-orders/{order_id}/verify", response_model=PlusOrderResponse)
def verify_plus_order(
    order_id: str,
    claims: dict[str, Any] = Depends(require_account),
) -> PlusOrderResponse:
    """
    Settles an on-chain Plus order by looking for the payment on the chain.

    Only TON is checked automatically: the other on-chain methods have no watcher
    yet, so they land in the admin review queue with the same flow as a card.
    """
    with db() as connection:
        user = load_account(connection, claims)
        row = connection.execute(
            "SELECT * FROM purchase_orders WHERE id=? AND user_id=?", (order_id, user["id"])
        ).fetchone()
        if not row:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "Order not found.")
        method = method_row(connection, row["method_id"] or "")
        if row["status"] == "paid":
            return plus_order_response(row, method)
        if datetime.fromisoformat(row["expires_at"]) <= utc_now():
            connection.execute("UPDATE purchase_orders SET status='expired' WHERE id=?", (order_id,))
            raise HTTPException(status.HTTP_410_GONE, "This order has expired. Start a new one.")
        if (row["method_id"] or "") != "ton":
            connection.execute(
                "UPDATE purchase_orders SET status='awaiting_review' WHERE id=?", (order_id,)
            )
            row = connection.execute(
                "SELECT * FROM purchase_orders WHERE id=?", (order_id,)
            ).fetchone()
            return plus_order_response(row, method)

        try:
            transaction_hash = find_ton_payment(row["amount_nano_ton"], row["memo"])
        except (requests.RequestException, KeyError, TypeError, ValueError):
            raise HTTPException(
                status.HTTP_503_SERVICE_UNAVAILABLE,
                "On-chain verification is temporarily unavailable.",
            )
        if transaction_hash:
            duplicate = connection.execute(
                "SELECT id FROM purchase_orders WHERE transaction_hash=? AND id<>?",
                (transaction_hash, order_id),
            ).fetchone()
            if duplicate:
                raise HTTPException(status.HTTP_409_CONFLICT, "This transaction was already used.")
            connection.execute(
                """UPDATE purchase_orders
                   SET status='paid', transaction_hash=?, verified_at=?
                   WHERE id=?""",
                (transaction_hash, utc_now().isoformat(), order_id),
            )
            grant_plus(connection, user["id"])
        row = connection.execute("SELECT * FROM purchase_orders WHERE id=?", (order_id,)).fetchone()
        return plus_order_response(row, method)


# ---------------------------------------------------------------------------
# Public app screenshots
# ---------------------------------------------------------------------------


class ScreenshotResponse(BaseModel):
    id: str
    image_url: str
    alt_fa: str
    alt_en: str
    sort_order: int
    size_bytes: int
    uploaded_at: str


def screenshot_response(row: sqlite3.Row) -> ScreenshotResponse:
    return ScreenshotResponse(
        id=row["id"],
        image_url=f"/v1/screenshots/{row['id']}/image",
        alt_fa=row["alt_fa"],
        alt_en=row["alt_en"],
        sort_order=row["sort_order"],
        size_bytes=row["size_bytes"],
        uploaded_at=row["uploaded_at"],
    )


@app.get("/v1/screenshots", response_model=list[ScreenshotResponse])
def public_screenshots() -> list[ScreenshotResponse]:
    with db() as connection:
        rows = connection.execute(
            "SELECT * FROM app_screenshots ORDER BY sort_order, uploaded_at, id"
        ).fetchall()
    return [screenshot_response(row) for row in rows]


@app.get("/v1/screenshots/{screenshot_id}/image", include_in_schema=False)
def screenshot_image(screenshot_id: str) -> FileResponse:
    with db() as connection:
        row = connection.execute(
            "SELECT * FROM app_screenshots WHERE id=?", (screenshot_id,)
        ).fetchone()
    if not row:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Screenshot not found.")
    path = (SCREENSHOT_DIR / row["stored_name"]).resolve()
    if path.parent != SCREENSHOT_DIR or not path.is_file():
        raise HTTPException(status.HTTP_404_NOT_FOUND, "The screenshot file is missing.")
    return FileResponse(
        path,
        media_type=row["media_type"],
        headers={"Cache-Control": "public, max-age=86400, immutable"},
    )


# ---------------------------------------------------------------------------
# Releases: public download metadata and the admin upload path
# ---------------------------------------------------------------------------


class ReleaseResponse(BaseModel):
    version_name: str
    version_code: int
    file_name: str
    size_bytes: int
    sha256: str
    release_notes_fa: str
    release_notes_en: str
    published_at: str
    download_url: str


def release_response(row: sqlite3.Row) -> ReleaseResponse:
    return ReleaseResponse(
        version_name=row["version_name"],
        version_code=row["version_code"],
        file_name=row["file_name"],
        size_bytes=row["size_bytes"],
        sha256=row["sha256"],
        release_notes_fa=row["release_notes_fa"],
        release_notes_en=row["release_notes_en"],
        published_at=row["published_at"],
        download_url=f"/v1/releases/{row['id']}/download",
    )


@app.get("/v1/releases/current", response_model=ReleaseResponse)
def current_release() -> ReleaseResponse:
    with db() as connection:
        row = connection.execute(
            "SELECT * FROM app_releases WHERE is_current=1 ORDER BY published_at DESC LIMIT 1"
        ).fetchone()
    if not row:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "No release has been published yet.")
    return release_response(row)


@app.get("/v1/releases/{release_id}/download", include_in_schema=False)
def download_release(release_id: str) -> FileResponse:
    """
    Serves an uploaded APK from outside the web root.

    The path comes from the database, is re-resolved, and must still be inside
    RELEASE_DIR, so a tampered row cannot turn this into arbitrary file read.
    """
    with db() as connection:
        row = connection.execute(
            "SELECT * FROM app_releases WHERE id=?", (release_id,)
        ).fetchone()
    if not row:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Release not found.")
    path = (RELEASE_DIR / row["stored_name"]).resolve()
    if path.parent != RELEASE_DIR or not path.is_file():
        raise HTTPException(status.HTTP_404_NOT_FOUND, "The release file is missing on the server.")
    return FileResponse(
        path,
        media_type="application/vnd.android.package-archive",
        filename=row["file_name"],
    )


# ---------------------------------------------------------------------------
# Admin panel
# ---------------------------------------------------------------------------


class AdminStats(BaseModel):
    users_total: int
    users_verified: int
    users_disabled: int
    plus_active: int
    orders_total: int
    orders_pending: int
    orders_awaiting_review: int
    orders_paid: int
    revenue_usd: float
    servers_total: int
    release_version: str | None = None


class AdminUserRow(BaseModel):
    id: str
    email: str
    username: str
    role: str
    plan: str
    verified: bool
    disabled: bool
    created_at: str
    last_login_at: str | None = None
    plus_expires_at: str | None = None
    plus_tenure_days: int = 0
    orders: int = 0
    must_change_password: bool = False


class AdminUserUpdate(BaseModel):
    role: str | None = Field(default=None, pattern="^(user|admin)$")
    disabled: bool | None = None
    verified: bool | None = None
    grant_plus_days: int | None = Field(default=None, ge=0, le=3650)


class AdminTemporaryPasswordResponse(BaseModel):
    user_id: str
    email: str
    username: str
    temporary_password: str
    expires_at: str


def generate_temporary_password() -> str:
    """Creates an unambiguous password that is safe to copy from the admin panel."""
    alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    random_part = "".join(secrets.choice(alphabet) for _ in range(16))
    return f"{random_part[:8]}-{random_part[8:]}!"


class AdminOrderRow(BaseModel):
    id: str
    product: str
    email: str
    username: str | None = None
    user_id: str | None = None
    method_id: str
    status: str
    usd_price: float
    amount_ton: float | None = None
    memo: str
    card_last4: str | None = None
    reference: str | None = None
    admin_note: str | None = None
    created_at: str
    expires_at: str
    reviewed_at: str | None = None
    reviewed_by: str | None = None


class AdminOrderReview(BaseModel):
    approve: bool
    note: str = Field(default="", max_length=500)
    plus_days: int = Field(default=PLUS_VALIDITY_DAYS, ge=1, le=3650)


class AdminMethodRow(BaseModel):
    id: str
    kind: str
    enabled: bool
    address: str
    network: str
    instructions: str
    requires_plus_days: int
    sort_order: int
    ready: bool
    updated_at: str


class AdminMethodUpdate(BaseModel):
    enabled: bool | None = None
    address: str | None = Field(default=None, max_length=200)
    network: str | None = Field(default=None, max_length=80)
    instructions: str | None = Field(default=None, max_length=1000)


@app.get("/v1/admin/stats", response_model=AdminStats)
def admin_stats(admin: dict[str, Any] = Depends(require_admin)) -> AdminStats:
    now_iso = utc_now().isoformat()
    with db() as connection:
        def scalar(sql: str, params: tuple[Any, ...] = ()) -> int:
            return int(connection.execute(sql, params).fetchone()[0])

        release = connection.execute(
            "SELECT version_name FROM app_releases WHERE is_current=1 LIMIT 1"
        ).fetchone()
        return AdminStats(
            users_total=scalar("SELECT COUNT(*) FROM users"),
            users_verified=scalar("SELECT COUNT(*) FROM users WHERE email_verified_at IS NOT NULL"),
            users_disabled=scalar("SELECT COUNT(*) FROM users WHERE disabled_at IS NOT NULL"),
            plus_active=scalar("SELECT COUNT(*) FROM plus_licenses WHERE expires_at > ?", (now_iso,)),
            orders_total=scalar("SELECT COUNT(*) FROM purchase_orders"),
            orders_pending=scalar("SELECT COUNT(*) FROM purchase_orders WHERE status='pending'"),
            orders_awaiting_review=scalar(
                "SELECT COUNT(*) FROM purchase_orders WHERE status='awaiting_review'"
            ),
            orders_paid=scalar("SELECT COUNT(*) FROM purchase_orders WHERE status='paid'"),
            revenue_usd=scalar(
                "SELECT COALESCE(SUM(usd_cents), 0) FROM purchase_orders WHERE status='paid'"
            ) / 100,
            servers_total=scalar("SELECT COUNT(*) FROM managed_servers"),
            release_version=release["version_name"] if release else None,
        )


@app.get("/v1/admin/users", response_model=list[AdminUserRow])
def admin_users(
    search: str = "",
    limit: int = 50,
    offset: int = 0,
    admin: dict[str, Any] = Depends(require_admin),
) -> list[AdminUserRow]:
    limit = max(1, min(limit, 200))
    offset = max(0, offset)
    term = f"%{search.strip().lower()}%" if search.strip() else None
    with db() as connection:
        if term:
            rows = connection.execute(
                """SELECT * FROM users
                   WHERE email LIKE ? OR username LIKE ?
                   ORDER BY created_at DESC LIMIT ? OFFSET ?""",
                (term, term, limit, offset),
            ).fetchall()
        else:
            rows = connection.execute(
                "SELECT * FROM users ORDER BY created_at DESC LIMIT ? OFFSET ?",
                (limit, offset),
            ).fetchall()

        licences = {
            row["id"]: row
            for row in connection.execute("SELECT * FROM plus_licenses").fetchall()
        }
        order_counts = {
            row["user_id"]: int(row["total"])
            for row in connection.execute(
                "SELECT user_id, COUNT(*) AS total FROM purchase_orders WHERE user_id IS NOT NULL GROUP BY user_id"
            ).fetchall()
        }

        result = []
        for user in rows:
            plan, _, _ = account_plan(connection, user)
            licence = licences.get(user["id"])
            result.append(AdminUserRow(
                id=user["id"],
                email=user["email"],
                username=user["username"],
                role=user_role(user),
                plan=plan,
                verified=bool(user_column(user, "email_verified_at")),
                disabled=bool(user_column(user, "disabled_at")),
                created_at=user["created_at"],
                # Older databases may predate this optional column.  The
                # compatibility accessor keeps one legacy row from making the
                # entire administrator user list fail with a 500 response.
                last_login_at=user_column(user, "last_login_at"),
                plus_expires_at=licence["expires_at"] if licence else None,
                plus_tenure_days=plus_tenure_days(connection, user),
                orders=order_counts.get(user["id"], 0),
                must_change_password=bool(user_column(user, "must_change_password")),
            ))
        return result


@app.post("/v1/admin/users/{user_id}", response_model=AdminUserRow)
def admin_update_user(
    user_id: str,
    request: AdminUserUpdate,
    admin: dict[str, Any] = Depends(require_admin),
) -> AdminUserRow:
    with db() as connection:
        user = connection.execute("SELECT * FROM users WHERE id=?", (user_id,)).fetchone()
        if not user:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "User not found.")
        # An admin cannot demote or suspend their own account: doing so through the
        # panel could leave the deployment with no reachable administrator.
        if user["id"] == admin["sub"] and (request.role == "user" or request.disabled):
            raise HTTPException(
                status.HTTP_409_CONFLICT,
                "You cannot remove your own administrator access.",
            )
        if user["email"].lower() in PERMANENT_PLUS_EMAILS and (request.role == "user" or request.disabled):
            raise HTTPException(status.HTTP_409_CONFLICT, "The owner account cannot be demoted or suspended.")

        now_iso = utc_now().isoformat()
        if request.role is not None:
            connection.execute("UPDATE users SET role=? WHERE id=?", (request.role, user_id))
        if request.disabled is not None:
            connection.execute(
                "UPDATE users SET disabled_at=? WHERE id=?",
                (now_iso if request.disabled else None, user_id),
            )
        if request.verified is not None:
            connection.execute(
                "UPDATE users SET email_verified_at=? WHERE id=?",
                (now_iso if request.verified else None, user_id),
            )
        if request.grant_plus_days:
            grant_plus(connection, user_id, request.grant_plus_days)

        user = connection.execute("SELECT * FROM users WHERE id=?", (user_id,)).fetchone()
        plan, _, _ = account_plan(connection, user)
        licence = connection.execute(
            "SELECT expires_at FROM plus_licenses WHERE id=?", (user_id,)
        ).fetchone()
        orders = int(connection.execute(
            "SELECT COUNT(*) FROM purchase_orders WHERE user_id=?", (user_id,)
        ).fetchone()[0])
        return AdminUserRow(
            id=user["id"],
            email=user["email"],
            username=user["username"],
            role=user_role(user),
            plan=plan,
            verified=bool(user_column(user, "email_verified_at")),
            disabled=bool(user_column(user, "disabled_at")),
            created_at=user["created_at"],
            last_login_at=user["last_login_at"],
            plus_expires_at=licence["expires_at"] if licence else None,
            plus_tenure_days=plus_tenure_days(connection, user),
            orders=orders,
            must_change_password=bool(user_column(user, "must_change_password")),
        )


@app.post(
    "/v1/admin/users/{user_id}/temporary-password",
    response_model=AdminTemporaryPasswordResponse,
)
def admin_create_temporary_password(
    user_id: str,
    admin: dict[str, Any] = Depends(require_admin),
) -> AdminTemporaryPasswordResponse:
    with db() as connection:
        user = connection.execute("SELECT * FROM users WHERE id=?", (user_id,)).fetchone()
        if not user:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "User not found.")
        if user_role(user) != "user" or user["id"] == admin["sub"]:
            raise HTTPException(
                status.HTTP_409_CONFLICT,
                "Temporary passwords can only be created for customer accounts.",
            )
        if user_column(user, "disabled_at"):
            raise HTTPException(status.HTTP_409_CONFLICT, "Reinstate this account before resetting its password.")

        temporary_password = generate_temporary_password()
        expires_at = (utc_now() + timedelta(hours=TEMPORARY_PASSWORD_HOURS)).isoformat()
        connection.execute(
            """UPDATE users
               SET password_hash=?, must_change_password=1,
                   temporary_password_expires_at=?, session_version=session_version+1
               WHERE id=?""",
            (hash_password(temporary_password), expires_at, user_id),
        )
        return AdminTemporaryPasswordResponse(
            user_id=user_id,
            email=user["email"],
            username=user["username"],
            temporary_password=temporary_password,
            expires_at=expires_at,
        )


@app.delete(
    "/v1/admin/users/{user_id}",
    status_code=status.HTTP_204_NO_CONTENT,
    response_class=Response,
)
def admin_delete_user(
    user_id: str,
    admin: dict[str, Any] = Depends(require_admin),
):
    with db() as connection:
        user = connection.execute("SELECT * FROM users WHERE id=?", (user_id,)).fetchone()
        if not user:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "User not found.")
        if user["id"] == admin["sub"] or user["email"].lower() in PERMANENT_PLUS_EMAILS:
            raise HTTPException(status.HTTP_409_CONFLICT, "This account cannot be deleted.")
        # Orders are kept for the record and de-linked, so revenue history survives.
        connection.execute("UPDATE purchase_orders SET user_id=NULL WHERE user_id=?", (user_id,))
        connection.execute("DELETE FROM plus_licenses WHERE id=?", (user_id,))
        connection.execute("DELETE FROM email_verifications WHERE email=?", (user["email"],))
        connection.execute("DELETE FROM users WHERE id=?", (user_id,))


@app.get("/v1/admin/orders", response_model=list[AdminOrderRow])
def admin_orders(
    status_filter: str = "",
    limit: int = 100,
    offset: int = 0,
    admin: dict[str, Any] = Depends(require_admin),
) -> list[AdminOrderRow]:
    limit = max(1, min(limit, 300))
    offset = max(0, offset)
    allowed = {"pending", "awaiting_review", "paid", "rejected", "expired"}
    wanted = status_filter.strip().lower()
    with db() as connection:
        if wanted and wanted in allowed:
            rows = connection.execute(
                """SELECT * FROM purchase_orders WHERE status=?
                   ORDER BY created_at DESC LIMIT ? OFFSET ?""",
                (wanted, limit, offset),
            ).fetchall()
        else:
            rows = connection.execute(
                "SELECT * FROM purchase_orders ORDER BY created_at DESC LIMIT ? OFFSET ?",
                (limit, offset),
            ).fetchall()
        usernames = {
            row["id"]: row["username"]
            for row in connection.execute("SELECT id, username FROM users").fetchall()
        }

    result = []
    for row in rows:
        user_id = user_column(row, "user_id")
        amount_nano = row["amount_nano_ton"] or 0
        result.append(AdminOrderRow(
            id=row["id"],
            product=row["product"],
            email=row["email"],
            username=usernames.get(user_id or ""),
            user_id=user_id,
            method_id=user_column(row, "method_id") or "ton",
            status=row["status"],
            usd_price=row["usd_cents"] / 100,
            amount_ton=amount_nano / 1_000_000_000 if amount_nano else None,
            memo=row["memo"],
            card_last4=user_column(row, "card_last4"),
            reference=user_column(row, "reference"),
            admin_note=user_column(row, "admin_note"),
            created_at=row["created_at"],
            expires_at=row["expires_at"],
            reviewed_at=user_column(row, "reviewed_at"),
            reviewed_by=user_column(row, "reviewed_by"),
        ))
    return result


@app.post("/v1/admin/orders/{order_id}/review", response_model=AdminOrderRow)
def admin_review_order(
    order_id: str,
    request: AdminOrderReview,
    admin: dict[str, Any] = Depends(require_admin),
) -> AdminOrderRow:
    """
    Approves or rejects a manually-paid order. Approving activates Plus on the
    buyer's account; both outcomes email the buyer.
    """
    with db() as connection:
        row = connection.execute(
            "SELECT * FROM purchase_orders WHERE id=?", (order_id,)
        ).fetchone()
        if not row:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "Order not found.")
        if row["status"] == "paid" and request.approve:
            raise HTTPException(status.HTTP_409_CONFLICT, "This order is already approved.")

        now_iso = utc_now().isoformat()
        user_id = user_column(row, "user_id")
        if request.approve:
            if not user_id:
                raise HTTPException(
                    status.HTTP_409_CONFLICT,
                    "This order has no linked account, so Plus cannot be activated.",
                )
            grant_plus(connection, user_id, request.plus_days)
            connection.execute(
                """UPDATE purchase_orders
                   SET status='paid', verified_at=?, reviewed_at=?, reviewed_by=?, admin_note=?
                   WHERE id=?""",
                (now_iso, now_iso, admin["email"], request.note.strip(), order_id),
            )
        else:
            connection.execute(
                """UPDATE purchase_orders
                   SET status='rejected', reviewed_at=?, reviewed_by=?, admin_note=?
                   WHERE id=?""",
                (now_iso, admin["email"], request.note.strip(), order_id),
            )
        row = connection.execute("SELECT * FROM purchase_orders WHERE id=?", (order_id,)).fetchone()
        username = None
        if user_id:
            found = connection.execute("SELECT username FROM users WHERE id=?", (user_id,)).fetchone()
            username = found["username"] if found else None

    # Mail is sent after the transaction commits, and a delivery problem does not
    # undo a completed review; the admin sees the state in the panel either way.
    try:
        mailer.send_order_reviewed(row["email"], request.approve, request.note)
    except (mailer.MailNotConfigured, mailer.MailSendFailed):
        pass

    amount_nano = row["amount_nano_ton"] or 0
    return AdminOrderRow(
        id=row["id"],
        product=row["product"],
        email=row["email"],
        username=username,
        user_id=user_id,
        method_id=user_column(row, "method_id") or "ton",
        status=row["status"],
        usd_price=row["usd_cents"] / 100,
        amount_ton=amount_nano / 1_000_000_000 if amount_nano else None,
        memo=row["memo"],
        card_last4=user_column(row, "card_last4"),
        reference=user_column(row, "reference"),
        admin_note=user_column(row, "admin_note"),
        created_at=row["created_at"],
        expires_at=row["expires_at"],
        reviewed_at=user_column(row, "reviewed_at"),
        reviewed_by=user_column(row, "reviewed_by"),
    )


def admin_method_row(row: sqlite3.Row) -> AdminMethodRow:
    kind = payments.method_kind(row["id"]) or row["kind"]
    ready = True
    if kind == "gateway":
        ready = payments.GATEWAY_READY
    elif kind == "manual":
        ready = bool((row["address"] or "").strip())
    return AdminMethodRow(
        id=row["id"],
        kind=kind,
        enabled=bool(row["enabled"]),
        address=row["address"] or "",
        network=row["network"] or "",
        instructions=row["instructions"] or "",
        requires_plus_days=int(row["requires_plus_days"] or 0),
        sort_order=int(row["sort_order"] or 0),
        ready=ready,
        updated_at=row["updated_at"],
    )


@app.get("/v1/admin/payment-methods", response_model=list[AdminMethodRow])
def admin_payment_methods(
    admin: dict[str, Any] = Depends(require_admin),
) -> list[AdminMethodRow]:
    with db() as connection:
        rows = connection.execute(
            "SELECT * FROM payment_methods ORDER BY sort_order, id"
        ).fetchall()
    return [admin_method_row(row) for row in rows]


@app.post("/v1/admin/payment-methods/{method_id}", response_model=AdminMethodRow)
def admin_update_payment_method(
    method_id: str,
    request: AdminMethodUpdate,
    admin: dict[str, Any] = Depends(require_admin),
) -> AdminMethodRow:
    with db() as connection:
        row = method_row(connection, method_id)
        if row is None:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "Unknown payment method.")
        kind = payments.method_kind(row["id"]) or row["kind"]
        if request.enabled and kind == "gateway" and not payments.GATEWAY_READY:
            raise HTTPException(
                status.HTTP_409_CONFLICT,
                "The payment gateway has no credentials yet, so enabling it would have no effect.",
            )
        if request.enabled and kind != "onchain":
            address = request.address if request.address is not None else (row["address"] or "")
            if not address.strip():
                raise HTTPException(
                    status.HTTP_422_UNPROCESSABLE_ENTITY,
                    "Set the card or account number before enabling this method.",
                )

        updates: list[str] = []
        values: list[Any] = []
        for column, value in (
            ("enabled", None if request.enabled is None else int(request.enabled)),
            ("address", None if request.address is None else request.address.strip()),
            ("network", None if request.network is None else request.network.strip()),
            ("instructions", None if request.instructions is None else request.instructions.strip()),
        ):
            if value is not None:
                updates.append(f"{column}=?")
                values.append(value)
        if updates:
            updates.append("updated_at=?")
            values.extend([utc_now().isoformat(), row["id"]])
            connection.execute(
                f"UPDATE payment_methods SET {', '.join(updates)} WHERE id=?", tuple(values)
            )
        row = method_row(connection, method_id)
        return admin_method_row(row)


@app.post("/v1/admin/screenshots", response_model=ScreenshotResponse)
def admin_upload_screenshot(
    alt_fa: str = Form(min_length=1, max_length=180),
    alt_en: str = Form(min_length=1, max_length=180),
    sort_order: int = Form(default=0, ge=0, le=10000),
    file: UploadFile = File(...),
    admin: dict[str, Any] = Depends(require_admin),
) -> ScreenshotResponse:
    """Store one safe raster screenshot for the public home-page gallery."""
    SCREENSHOT_DIR.mkdir(mode=0o700, parents=True, exist_ok=True)
    screenshot_id = str(uuid.uuid4())
    temporary = SCREENSHOT_DIR / f"{screenshot_id}.upload"
    digest = hashlib.sha256()
    size = 0
    try:
        with temporary.open("wb") as handle:
            while True:
                chunk = file.file.read(1024 * 1024)
                if not chunk:
                    break
                size += len(chunk)
                if size > SCREENSHOT_MAX_BYTES:
                    raise HTTPException(
                        status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                        f"The image exceeds the {SCREENSHOT_MAX_BYTES // (1024 * 1024)} MB limit.",
                    )
                digest.update(chunk)
                handle.write(chunk)
    except HTTPException:
        temporary.unlink(missing_ok=True)
        raise
    except OSError as error:
        temporary.unlink(missing_ok=True)
        raise HTTPException(
            status.HTTP_500_INTERNAL_SERVER_ERROR, "The screenshot could not be saved."
        ) from error
    finally:
        file.file.close()

    if size == 0:
        temporary.unlink(missing_ok=True)
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "The uploaded image is empty.")

    with temporary.open("rb") as handle:
        signature = handle.read(12)
    if signature.startswith(b"\x89PNG\r\n\x1a\n"):
        extension, media_type = ".png", "image/png"
    elif signature.startswith(b"\xff\xd8\xff"):
        extension, media_type = ".jpg", "image/jpeg"
    elif signature.startswith(b"RIFF") and signature[8:12] == b"WEBP":
        extension, media_type = ".webp", "image/webp"
    else:
        temporary.unlink(missing_ok=True)
        raise HTTPException(
            status.HTTP_422_UNPROCESSABLE_ENTITY,
            "Only PNG, JPEG, and WebP screenshots are supported.",
        )

    stored_name = f"{screenshot_id}{extension}"
    target = SCREENSHOT_DIR / stored_name
    temporary.replace(target)
    now_iso = utc_now().isoformat()
    try:
        with db() as connection:
            connection.execute(
                """INSERT INTO app_screenshots
                   (id, stored_name, media_type, size_bytes, sha256, alt_fa, alt_en,
                    sort_order, uploaded_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                (
                    screenshot_id,
                    stored_name,
                    media_type,
                    size,
                    digest.hexdigest(),
                    alt_fa.strip(),
                    alt_en.strip(),
                    sort_order,
                    now_iso,
                ),
            )
            row = connection.execute(
                "SELECT * FROM app_screenshots WHERE id=?", (screenshot_id,)
            ).fetchone()
    except Exception:
        target.unlink(missing_ok=True)
        raise
    return screenshot_response(row)


@app.get("/v1/admin/screenshots", response_model=list[ScreenshotResponse])
def admin_screenshots(admin: dict[str, Any] = Depends(require_admin)) -> list[ScreenshotResponse]:
    return public_screenshots()


@app.delete(
    "/v1/admin/screenshots/{screenshot_id}",
    status_code=status.HTTP_204_NO_CONTENT,
    response_class=Response,
)
def admin_delete_screenshot(
    screenshot_id: str,
    admin: dict[str, Any] = Depends(require_admin),
):
    with db() as connection:
        row = connection.execute(
            "SELECT * FROM app_screenshots WHERE id=?", (screenshot_id,)
        ).fetchone()
        if not row:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "Screenshot not found.")
        connection.execute("DELETE FROM app_screenshots WHERE id=?", (screenshot_id,))
    path = (SCREENSHOT_DIR / row["stored_name"]).resolve()
    if path.parent == SCREENSHOT_DIR:
        path.unlink(missing_ok=True)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@app.post("/v1/admin/releases", response_model=ReleaseResponse)
def admin_upload_release(
    version_name: str = Form(min_length=1, max_length=40),
    version_code: int = Form(ge=1),
    release_notes_fa: str = Form(default="", max_length=2000),
    release_notes_en: str = Form(default="", max_length=2000),
    file: UploadFile = File(...),
    admin: dict[str, Any] = Depends(require_admin),
) -> ReleaseResponse:
    """
    Stores an uploaded APK and makes it the current release.

    The upload is constrained three ways: only an admin may call it, the extension
    must be `.apk`, and the stream is cut off at RELEASE_MAX_BYTES while being
    written, so a large body cannot fill the disk. The stored name is generated,
    never taken from the client, so a crafted filename cannot escape the directory.
    """
    original = Path(file.filename or "app.apk").name
    if not original.lower().endswith(".apk"):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Only an .apk file can be uploaded.")

    RELEASE_DIR.mkdir(mode=0o700, parents=True, exist_ok=True)
    release_id = str(uuid.uuid4())
    stored_name = f"{release_id}.apk"
    target = RELEASE_DIR / stored_name
    digest = hashlib.sha256()
    size = 0
    try:
        with target.open("wb") as handle:
            while True:
                chunk = file.file.read(1024 * 1024)
                if not chunk:
                    break
                size += len(chunk)
                if size > RELEASE_MAX_BYTES:
                    raise HTTPException(
                        status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                        f"The file exceeds the {RELEASE_MAX_BYTES // (1024 * 1024)} MB limit.",
                    )
                digest.update(chunk)
                handle.write(chunk)
    except HTTPException:
        target.unlink(missing_ok=True)
        raise
    except OSError as error:
        target.unlink(missing_ok=True)
        raise HTTPException(status.HTTP_500_INTERNAL_SERVER_ERROR, "The file could not be saved.") from error
    finally:
        file.file.close()

    if size == 0:
        target.unlink(missing_ok=True)
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "The uploaded file is empty.")

    # An APK is a zip; this catches a mis-picked file before it is published.
    with target.open("rb") as handle:
        if handle.read(2) != b"PK":
            target.unlink(missing_ok=True)
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "This file is not a valid APK.")

    now_iso = utc_now().isoformat()
    with db() as connection:
        connection.execute("UPDATE app_releases SET is_current=0 WHERE is_current=1")
        connection.execute(
            """INSERT INTO app_releases
               (id, version_name, version_code, file_name, stored_name, size_bytes, sha256,
                release_notes_fa, release_notes_en, published_at, is_current)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)""",
            (
                release_id, version_name.strip(), int(version_code), original, stored_name,
                size, digest.hexdigest(), release_notes_fa.strip(), release_notes_en.strip(),
                now_iso,
            ),
        )
        row = connection.execute("SELECT * FROM app_releases WHERE id=?", (release_id,)).fetchone()
    return release_response(row)


@app.get("/v1/admin/releases", response_model=list[ReleaseResponse])
def admin_releases(admin: dict[str, Any] = Depends(require_admin)) -> list[ReleaseResponse]:
    with db() as connection:
        rows = connection.execute(
            "SELECT * FROM app_releases ORDER BY published_at DESC LIMIT 50"
        ).fetchall()
    return [release_response(row) for row in rows]


@app.delete(
    "/v1/admin/releases/{release_id}",
    status_code=status.HTTP_204_NO_CONTENT,
    response_class=Response,
)
def admin_delete_release(
    release_id: str,
    admin: dict[str, Any] = Depends(require_admin),
):
    with db() as connection:
        row = connection.execute("SELECT * FROM app_releases WHERE id=?", (release_id,)).fetchone()
        if not row:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "Release not found.")
        connection.execute("DELETE FROM app_releases WHERE id=?", (release_id,))
        path = (RELEASE_DIR / row["stored_name"]).resolve()
        if path.parent == RELEASE_DIR:
            path.unlink(missing_ok=True)
        # Publishing falls back to the newest remaining upload rather than leaving
        # the download page empty after a deletion.
        newest = connection.execute(
            "SELECT id FROM app_releases ORDER BY published_at DESC LIMIT 1"
        ).fetchone()
        if newest:
            connection.execute("UPDATE app_releases SET is_current=1 WHERE id=?", (newest["id"],))
