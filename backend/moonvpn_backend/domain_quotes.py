"""Live Cloudflare Registrar quotes for standard, available domains."""
from __future__ import annotations

import os
import re
from dataclasses import dataclass
from decimal import Decimal, InvalidOperation, ROUND_CEILING

import requests

EXTENSIONS = (
    "com", "net", "org", "info", "xyz", "online", "site", "shop", "dev", "app",
    "cloud", "tech", "space", "website", "me", "co", "io", "biz", "store", "live",
)
SERVICE_PERCENT = 30


class DomainQuoteUnavailable(Exception):
    pass


@dataclass(frozen=True)
class DomainQuote:
    name: str
    registration_cents: int
    renewal_cents: int

    @property
    def service_cents(self) -> int:
        return (self.registration_cents * SERVICE_PERCENT + 99) // 100

    @property
    def total_cents(self) -> int:
        return self.registration_cents + self.service_cents

    def public(self) -> dict[str, str | float]:
        return {
            "domain_name": self.name,
            "currency": "USD",
            "provider_usd_price": self.registration_cents / 100,
            "service_fee_usd": self.service_cents / 100,
            "usd_price": self.total_cents / 100,
            "renewal_usd_price": self.renewal_cents / 100,
        }


def domain_label(value: str) -> str:
    label = value.strip().lower().split(".", 1)[0]
    if not re.fullmatch(r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?", label):
        raise ValueError("Enter a valid domain name using letters, digits or hyphens.")
    return label


def _cents(value: object) -> int:
    try:
        amount = Decimal(str(value))
    except InvalidOperation as error:
        raise DomainQuoteUnavailable("Registrar returned invalid pricing.") from error
    if not amount.is_finite() or amount <= 0:
        raise DomainQuoteUnavailable("Registrar returned invalid pricing.")
    return int((amount * 100).to_integral_value(rounding=ROUND_CEILING))


def check_domains(names: list[str]) -> list[DomainQuote]:
    account = os.getenv("MOONGATE_CLOUDFLARE_ACCOUNT_ID", "").strip()
    token = os.getenv("MOONGATE_CLOUDFLARE_REGISTRAR_TOKEN", "").strip()
    if not re.fullmatch(r"[a-fA-F0-9]{32}", account) or not token:
        raise DomainQuoteUnavailable("Live domain pricing is not configured.")
    if not names or len(names) > 20:
        raise ValueError("Check between one and twenty domains.")
    try:
        response = requests.post(
            f"https://api.cloudflare.com/client/v4/accounts/{account}/registrar/domain-check",
            headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
            json={"domains": names},
            timeout=20,
        )
        response.raise_for_status()
        payload = response.json()
    except (requests.RequestException, ValueError) as error:
        raise DomainQuoteUnavailable("Registrar pricing is temporarily unavailable.") from error
    if payload.get("success") is not True:
        raise DomainQuoteUnavailable("Registrar pricing is temporarily unavailable.")
    requested = set(names)
    quotes = []
    for item in payload.get("result", {}).get("domains", []):
        name = item.get("name", "").lower()
        if name not in requested or item.get("registrable") is not True:
            continue
        if item.get("tier", "standard") != "standard":
            continue
        pricing = item.get("pricing") or {}
        if pricing.get("currency") != "USD":
            continue
        quotes.append(DomainQuote(
            name=name,
            registration_cents=_cents(pricing.get("registration_cost")),
            renewal_cents=_cents(pricing.get("renewal_cost")),
        ))
    return quotes


def cheapest_five(value: str) -> list[DomainQuote]:
    label = domain_label(value)
    names = [f"{label}.{extension}" for extension in EXTENSIONS]
    return sorted(check_domains(names), key=lambda quote: (quote.total_cents, quote.name))[:5]


def quote_selected(value: str) -> DomainQuote:
    name = value.strip().lower()
    if not re.fullmatch(r"[a-z0-9-]{1,63}\.[a-z0-9.]{2,63}", name):
        raise ValueError("Enter a valid domain name.")
    quotes = check_domains([name])
    if not quotes:
        raise ValueError("The selected domain is unavailable or cannot be registered.")
    return quotes[0]
