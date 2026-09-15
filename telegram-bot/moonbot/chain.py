"""
On-chain settlement for TON.

Only TON is checked automatically. Every other network is seeded as a manual
method: polling a chain the bot does not understand and calling it "verified"
would settle unpaid orders, which is worse than asking an admin to look.

Three rules make a settlement safe here:
  1. The memo must match exactly. It is the only link between a transfer and an
     order, so a transfer without it settles nothing.
  2. The received amount must be at least the quoted amount. Paying more is the
     buyer's business; paying less is not a payment.
  3. A transaction hash may fund exactly one order, enforced by a UNIQUE index in
     `settled_payments` rather than by a prior SELECT — two concurrent taps both
     pass a read and only one can win the write.
"""
from __future__ import annotations

import logging
import sqlite3
from typing import Any

import requests

from . import config, db

log = logging.getLogger("moonbot.chain")

TONCENTER = "https://toncenter.com/api/v2/getTransactions"
COINGECKO = "https://api.coingecko.com/api/v3/simple/price"

# CoinGecko ids per method. A method absent from this map cannot be quoted, which
# is why only these are ever offered as on-chain.
RATE_IDS: dict[str, str] = {
    "ton": "the-open-network",
    "usdt-trc20": "tether",
    "usdt-bep20": "tether",
    "usdt-ton": "tether",
    "btc": "bitcoin",
    "trx": "tron",
}

TICKERS: dict[str, str] = {
    "ton": "TON",
    "usdt-trc20": "USDT",
    "usdt-bep20": "USDT",
    "usdt-ton": "USDT",
    "btc": "BTC",
    "trx": "TRX",
}

# A rate outside this band means the feed returned something wrong — a decimal
# slip here would quote an order at a hundredth of its price.
SANE_RANGE: dict[str, tuple[float, float]] = {
    "the-open-network": (0.1, 1000.0),
    "tether": (0.5, 2.0),
    "bitcoin": (1000.0, 5_000_000.0),
    "tron": (0.001, 100.0),
}


class RateUnavailable(RuntimeError):
    """The price feed failed or answered implausibly."""


class ChainUnavailable(RuntimeError):
    """The chain explorer failed."""


def usd_rate(method_id: str) -> float:
    """USD price of one unit of the method's asset."""
    coin_id = RATE_IDS.get(method_id)
    if not coin_id:
        raise RateUnavailable(f"No rate source for {method_id}.")
    try:
        response = requests.get(
            COINGECKO,
            params={"ids": coin_id, "vs_currencies": "usd"},
            timeout=10,
            headers={"Accept": "application/json", "User-Agent": "MoonGateBot/1.0"},
        )
        response.raise_for_status()
        price = float(response.json()[coin_id]["usd"])
    except (requests.RequestException, KeyError, TypeError, ValueError) as error:
        raise RateUnavailable(str(error)) from error

    low, high = SANE_RANGE.get(coin_id, (0.0, float("inf")))
    if not low <= price <= high:
        raise RateUnavailable(f"{coin_id} quoted at {price}, outside the safety range.")
    return price


def quote_nano(price_cents: int, method_id: str) -> tuple[int, float]:
    """
    Converts a USD price into the smallest unit of the asset.

    Nine decimals is TON's precision and is used as the storage unit for every
    on-chain method, so one integer column serves all of them. Rounding is always
    up: quoting down by one nanoton would make a correct payment look short.
    """
    import math

    rate = usd_rate(method_id)
    nano = math.ceil((price_cents / 100) / rate * 1_000_000_000)
    return nano, rate


def _fetch_transactions(limit: int = 100) -> list[dict[str, Any]]:
    wallet = config.ton_wallet()
    if not wallet:
        raise ChainUnavailable("MOONBOT_TON_WALLET is not set.")
    params: dict[str, Any] = {"address": wallet, "limit": limit, "archival": "true"}
    key = config.toncenter_key()
    headers = {"Accept": "application/json", "User-Agent": "MoonGateBot/1.0"}
    if key:
        # The keyed endpoint allows a far higher rate; without it toncenter throttles
        # at roughly one request per second, which a busy poll loop will hit.
        headers["X-API-Key"] = key
    try:
        response = requests.get(TONCENTER, params=params, timeout=15, headers=headers)
        response.raise_for_status()
        return list(response.json().get("result", []))
    except (requests.RequestException, ValueError, TypeError) as error:
        raise ChainUnavailable(str(error)) from error


def find_payment(memo: str, amount_nano: int) -> tuple[str, int] | None:
    """
    Looks for an incoming transfer carrying `memo` worth at least `amount_nano`.

    Returns (transaction_hash, received_nano), or None when nothing matches yet.
    """
    wanted = memo.strip()
    if not wanted:
        return None
    for transaction in _fetch_transactions():
        incoming = transaction.get("in_msg") or {}
        if str(incoming.get("message", "")).strip() != wanted:
            continue
        try:
            received = int(incoming.get("value", 0))
        except (TypeError, ValueError):
            continue
        if received < amount_nano:
            # Right memo, short amount: log it, because this is the case a buyer
            # will complain about and the operator needs the number.
            log.info("memo %s underpaid: %d < %d", wanted, received, amount_nano)
            continue
        tx_hash = str(transaction.get("transaction_id", {}).get("hash", "")).strip()
        if tx_hash:
            return tx_hash, received
    return None


def claim_payment(connection: sqlite3.Connection, tx_hash: str, order_id: str, amount_nano: int) -> bool:
    """
    Binds a transaction to an order, once.

    Returns False when this transaction already settled some order — including
    this one on a second tap — so the caller can treat a repeat as "already paid"
    rather than granting twice.
    """
    try:
        connection.execute(
            "INSERT INTO settled_payments (tx_hash, order_id, amount_nano, settled_at) VALUES (?, ?, ?, ?)",
            (tx_hash, order_id, amount_nano, db.iso(db.utc_now())),
        )
    except sqlite3.IntegrityError:
        return False
    return True


def ticker(method_id: str) -> str:
    return TICKERS.get(method_id, method_id.upper())
