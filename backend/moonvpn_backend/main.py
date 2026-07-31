from __future__ import annotations

import base64
import hashlib
import hmac
import json
import math
import os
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

APP_VERSION = "0.1.0"
FREE_VALIDITY_DAYS = 7
PLUS_VALIDITY_DAYS = 30
PLUS_PRICE_NANO_TON = 4_000_000_000
PACKAGE_NAME = os.getenv("ANDROID_PACKAGE_NAME", "com.moonvpn.freedom")
DB_PATH = Path(os.getenv("MOONVPN_DB_PATH", "/var/lib/moonvpn-backend/moonvpn.db"))
MASTER_KEY = base64.urlsafe_b64decode(os.environ["MOONVPN_MASTER_KEY"])
TOKEN_KEY = base64.urlsafe_b64decode(os.environ["MOONVPN_TOKEN_KEY"])
DEVICE_HASH_KEY = base64.urlsafe_b64decode(os.environ["MOONVPN_DEVICE_HASH_KEY"])
GOOGLE_CLOUD_PROJECT = os.getenv("GOOGLE_CLOUD_PROJECT", "")
TON_WALLET = os.getenv(
    "MOONVPN_TON_WALLET",
    "UQDkEMtTVrL9RjaWEdANbp3cSVqLhKFcGRrUPOOuDa2YYk9u",
)
ALLOW_TEST_INTEGRITY = os.getenv("MOONVPN_ALLOW_TEST_INTEGRITY", "false").lower() == "true"
ACME_WEBROOT = Path(
    os.getenv("MOONVPN_ACME_WEBROOT", "/var/lib/moonvpn-backend/acme")
).resolve()

if len(MASTER_KEY) != 32 or len(TOKEN_KEY) < 32 or len(DEVICE_HASH_KEY) < 32:
    raise RuntimeError("Backend keys must decode to at least 32 bytes; master key must be exactly 32 bytes.")

app = FastAPI(
    title="MoonVPN Freedom Backend",
    version=APP_VERSION,
    docs_url=None,
    redoc_url=None,
)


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
            """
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


def ton_usd_price() -> float:
    response = requests.get(
        "https://api.coingecko.com/api/v3/simple/price",
        params={"ids": "the-open-network", "vs_currencies": "usd"},
        timeout=10,
        headers={"Accept": "application/json", "User-Agent": "MoonVPN-Freedom/1.0"},
    )
    response.raise_for_status()
    price = float(response.json()["the-open-network"]["usd"])
    if not 0.1 <= price <= 1000:
        raise ValueError("TON price is outside the safety range.")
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
    prices = {"server": 2000, "domain": 600}
    if product not in prices:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Unsupported product.")
    if "@" not in request.email or "." not in request.email.rsplit("@", 1)[-1]:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Invalid email.")
    try:
        price = ton_usd_price()
    except (requests.RequestException, KeyError, TypeError, ValueError):
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "TON price is temporarily unavailable.")
    usd_cents = prices[product]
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
                order_id, product, request.email.lower().strip(), request.note.strip(),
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
        headers={"Accept": "application/json", "User-Agent": "MoonVPN-Freedom/1.0"},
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
        headers={"Accept": "application/json", "User-Agent": "MoonVPN-Freedom/1.0"},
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
def verify_plus_payment(request: PlusVerificationRequest) -> PlusVerificationResponse:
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
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "TON verification unavailable.")
    if not verified:
        return PlusVerificationResponse(verified=False, message="No exact 4 TON payment was found.")

    now = utc_now()
    with db() as connection:
        current = None
        if request.license_id:
            current = connection.execute(
                "SELECT * FROM plus_licenses WHERE id=?", (request.license_id,)
            ).fetchone()
        license_id = current["id"] if current else str(uuid.uuid4())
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
            raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "TON verification unavailable.")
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
