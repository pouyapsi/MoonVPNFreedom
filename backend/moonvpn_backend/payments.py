"""
Payment method catalogue.

This module holds the *shape* of every method the site can offer, not its live
state: the address, the instructions and the on/off switch are stored per method
in the `payment_methods` table and edited by an admin. Seeding reads the defaults
below once, so adding a method here makes it appear (disabled) after a restart
without touching an existing row.

`kind` decides how a payment is confirmed:
  * ``onchain``  — the backend watches the chain and settles the order itself.
  * ``manual``   — the buyer submits a reference and an admin approves it.
  * ``gateway``  — a hosted redirect flow. Present but inert until credentials
                   exist; see `GATEWAY_READY`.

Nothing here contains a secret. Wallet addresses are public by nature, and the
card number is supplied by the admin at runtime, never committed.
"""
from __future__ import annotations

from typing import Any, Literal

MethodKind = Literal["onchain", "manual", "gateway"]

# Card-to-card is deliberately restricted: it costs an admin a manual review, so
# it is offered only to accounts with a long Plus history. Tenure is measured
# from the creation of the account's Plus licence (see plus_tenure_days).
CARD_MIN_PLUS_DAYS = 183

# No Iranian gateway credentials are held by this project. The method is seeded so
# an admin can see it, but enabling it without a merchant id and key does nothing.
GATEWAY_READY = False


class PaymentMethodDefault:
    """One seed row. Kept as a plain class so the fields are self-documenting."""

    __slots__ = ("id", "kind", "network", "sort_order", "enabled_by_default", "requires_plus_days")

    def __init__(
        self,
        id: str,
        kind: MethodKind,
        network: str = "",
        sort_order: int = 0,
        enabled_by_default: bool = False,
        requires_plus_days: int = 0,
    ) -> None:
        self.id = id
        self.kind = kind
        self.network = network
        self.sort_order = sort_order
        self.enabled_by_default = enabled_by_default
        self.requires_plus_days = requires_plus_days


# Order here is the order an admin sees; `sort_order` drives the public list.
PAYMENT_METHOD_DEFAULTS: tuple[PaymentMethodDefault, ...] = (
    PaymentMethodDefault("ton", "onchain", "TON", 10, enabled_by_default=True),
    PaymentMethodDefault("usdt-trc20", "onchain", "TRON (TRC20)", 20),
    PaymentMethodDefault("usdt-bep20", "onchain", "BNB Smart Chain (BEP20)", 30),
    PaymentMethodDefault("bnb-bep20", "onchain", "BNB Smart Chain (BEP20)", 40),
    PaymentMethodDefault("btc", "onchain", "Bitcoin", 50),
    PaymentMethodDefault(
        "card-to-card",
        "manual",
        "",
        60,
        requires_plus_days=CARD_MIN_PLUS_DAYS,
    ),
    PaymentMethodDefault("ir-gateway", "gateway", "", 70),
)

METHOD_IDS = frozenset(method.id for method in PAYMENT_METHOD_DEFAULTS)

DEFAULTS_BY_ID: dict[str, PaymentMethodDefault] = {
    method.id: method for method in PAYMENT_METHOD_DEFAULTS
}


def is_known_method(method_id: str) -> bool:
    return method_id.strip().lower() in METHOD_IDS


def method_kind(method_id: str) -> MethodKind | None:
    default = DEFAULTS_BY_ID.get(method_id.strip().lower())
    return default.kind if default else None


def public_method(row: Any, *, plus_tenure_days: int) -> dict[str, Any] | None:
    """
    Projects a `payment_methods` row for the buyer.

    Returns None when the caller may not use the method, so a restricted option
    never appears with an address the caller cannot legitimately pay to.
    """
    method_id = row["id"]
    default = DEFAULTS_BY_ID.get(method_id)
    if default is None or not row["enabled"]:
        return None
    if default.kind == "gateway" and not GATEWAY_READY:
        return None

    required = int(row["requires_plus_days"] or 0)
    if required and plus_tenure_days < required:
        return None

    return {
        "id": method_id,
        "kind": default.kind,
        "network": row["network"] or default.network,
        "address": row["address"] or "",
        "instructions": row["instructions"] or "",
        "needs_receipt": default.kind == "manual",
    }
