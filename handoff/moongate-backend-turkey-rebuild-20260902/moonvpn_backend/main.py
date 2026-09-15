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
from fastapi import Depends, FastAPI, Header, HTTPException, status
from fastapi.responses import PlainTextResponse
from google.auth.transport.requests import AuthorizedSession
from pydantic import BaseModel, Field

from .moongate_site import router as moongate_site_router

APP_VERSION = "0.1.0"
FREE_VALIDITY_DAYS = 7
PLUS_VALIDITY_DAYS = 30
PLUS_PRICE_NANO_TON = 4_000_000_000
AUTH_SESSION_DAYS = 30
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
ALLOW_TEST_INTEGRITY = os.getenv("MOONVPN_ALLOW_TEST_INTEGRITY", "false").lower() == "true"
PERMANENT_PLUS_EMAILS = {
    value.strip().lower()
    for value in os.getenv(
        "MOONVPN_PERMANENT_PLUS_EMAILS",
        "pashaie.pouya@gmail.com",
    ).split(",")
    if value.strip()
}
OWNER_USERNAME = os.getenv("MOONVPN_OWNER_USERNAME", "pouya").strip().lower()
OWNER_PASSWORD_HASH = os.getenv("MOONVPN_OWNER_PASSWORD_HASH", "").strip()
ACME_WEBROOT = Path(
    os.getenv(
        "MOONGATE_ACME_WEBROOT",
        os.getenv("MOONVPN_ACME_WEBROOT", "/var/lib/moongate-backend/acme"),
    )
).resolve()

if len(MASTER_KEY) != 32 or len(TOKEN_KEY) < 32 or len(DEVICE_HASH_KEY) < 32:
    raise RuntimeError("Backend keys must decode to at least 32 bytes; master key must be exactly 32 bytes.")

app = FastAPI(
    title="MoonGate Backend",
    version=APP_VERSION,
    docs_url=None,
    redoc_url=None,
)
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
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Invalid or expired entitlement.")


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
            """
        )
        if OWNER_PASSWORD_HASH and PERMANENT_PLUS_EMAILS:
            owner_email = sorted(PERMANENT_PLUS_EMAILS)[0]
            existing = connection.execute(
                "SELECT id FROM users WHERE email=? OR username=?",
                (owner_email, OWNER_USERNAME),
            ).fetchone()
            if not existing:
                connection.execute(
                    """INSERT INTO users
                       (id, email, username, password_hash, created_at)
                       VALUES (?, ?, ?, ?, ?)""",
                    (
                        str(uuid.uuid4()), owner_email, OWNER_USERNAME,
                        OWNER_PASSWORD_HASH, utc_now().isoformat(),
                    ),
                )


@app.on_event("startup")
def startup() -> None:
    initialize_database()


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


class UserAuthResponse(BaseModel):
    token: str
    user_id: str
    email: str
    username: str
    plan: str
    expires_at: int | None = None
    permanent: bool = False
    message: str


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
    )


@app.post("/v1/auth/register", response_model=UserAuthResponse)
def register_user(request: UserRegisterRequest) -> UserAuthResponse:
    email = normalize_email(request.email)
    username = normalize_username(request.username)
    validate_account_password(request.password)
    if email in PERMANENT_PLUS_EMAILS:
        raise HTTPException(status.HTTP_409_CONFLICT, "This account already exists. Sign in instead.")
    now = utc_now().isoformat()
    user_id = str(uuid.uuid4())
    with db() as connection:
        duplicate = connection.execute(
            "SELECT id FROM users WHERE email=? OR username=?",
            (email, username),
        ).fetchone()
        if duplicate:
            raise HTTPException(status.HTTP_409_CONFLICT, "Email or username is already registered.")
        connection.execute(
            """INSERT INTO users
               (id, email, username, password_hash, created_at)
               VALUES (?, ?, ?, ?, ?)""",
            (user_id, email, username, hash_password(request.password), now),
        )
        user = connection.execute("SELECT * FROM users WHERE id=?", (user_id,)).fetchone()
        return user_auth_response(connection, user, "Account created. Plus requires 4 GRAM every 30 days.")


@app.post("/v1/auth/login", response_model=UserAuthResponse)
def login_user(request: UserLoginRequest) -> UserAuthResponse:
    identifier = request.identifier.strip().lower()
    validate_account_password(request.password)
    with db() as connection:
        user = connection.execute(
            "SELECT * FROM users WHERE email=? OR username=?",
            (identifier, identifier),
        ).fetchone()
        if not user or not verify_password(request.password, user["password_hash"]):
            raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Email/username or password is incorrect.")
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
# submit a cheaper value. Values below were transcribed from the monthly prices
# visible in the provider catalogue screenshots supplied on 2026-08-11. The public
# catalogue and every order apply the same 30 percent service margin. A wallet's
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
    return (base_cents * 130 + 99) // 100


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
    try:
        price = ton_usd_price()
    except (requests.RequestException, KeyError, TypeError, ValueError):
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "GRAM (Toncoin) price is temporarily unavailable.")
    if product == "server":
        plan = find_server_plan(request.sku)
        if not plan:
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Select a valid server plan.")
        usd_cents = customer_server_price_cents(plan["base_cents"])
        stored_note = f"Server plan: {plan['provider']} {plan['name']} ({plan['sku']})\n{request.note.strip()}".strip()
    else:
        if request.sku:
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "A domain order must not include a server plan.")
        usd_cents = 600
        stored_note = request.note.strip()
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
    response = requests.get(
        "https://toncenter.com/api/v2/getTransactions",
        params={"address": TON_WALLET, "limit": 100, "archival": "true"},
        timeout=15,
        headers={"Accept": "application/json", "User-Agent": "MoonGate/1.0"},
    )
    response.raise_for_status()
    for transaction in response.json().get("result", []):
        incoming = transaction.get("in_msg") or {}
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
    response = requests.get(
        "https://toncenter.com/api/v2/getTransactions",
        params={"address": TON_WALLET, "limit": 100, "archival": "true"},
        timeout=15,
        headers={"Accept": "application/json", "User-Agent": "MoonGate/1.0"},
    )
    response.raise_for_status()
    for transaction in response.json().get("result", []):
        current_hash = str(transaction.get("transaction_id", {}).get("hash", "")).strip()
        incoming = transaction.get("in_msg") or {}
        if not hmac.compare_digest(current_hash, transaction_hash.strip()):
            continue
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
