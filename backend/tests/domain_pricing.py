"""Tests for server margin and live Registrar quote selection."""
from __future__ import annotations

import base64
import os
import tempfile
from pathlib import Path
from unittest.mock import patch

from fastapi.testclient import TestClient

os.environ.setdefault("MOONVPN_MASTER_KEY", base64.urlsafe_b64encode(os.urandom(32)).decode())
os.environ.setdefault("MOONVPN_TOKEN_KEY", base64.urlsafe_b64encode(os.urandom(32)).decode())
os.environ.setdefault("MOONVPN_DEVICE_HASH_KEY", base64.urlsafe_b64encode(os.urandom(32)).decode())
os.environ["MOONGATE_DB_PATH"] = str(Path(tempfile.mkdtemp()) / "quotes.db")
os.environ["MOONGATE_CLOUDFLARE_ACCOUNT_ID"] = "a" * 32
os.environ["MOONGATE_CLOUDFLARE_REGISTRAR_TOKEN"] = "test-token"

from moonvpn_backend.domain_quotes import cheapest_five, quote_selected  # noqa: E402
from moonvpn_backend.main import app, customer_server_price_cents, initialize_database  # noqa: E402


class FakeResponse:
    def __init__(self, names: list[str]):
        self.names = names

    def raise_for_status(self) -> None:
        pass

    def json(self) -> dict:
        return {
            "success": True,
            "result": {"domains": [
                {
                    "name": name,
                    "registrable": name.endswith(".com") or name.endswith(".net") or name.endswith(".xyz")
                    or name.endswith(".shop") or name.endswith(".dev") or name.endswith(".app"),
                    "tier": "standard",
                    "pricing": {"currency": "USD", "registration_cost": str(5 + index),
                                "renewal_cost": str(7 + index)},
                }
                for index, name in enumerate(self.names)
            ]},
        }


def fake_post(url: str, *, headers: dict, json: dict, timeout: int) -> FakeResponse:
    assert url.endswith("/registrar/domain-check")
    assert headers["Authorization"].startswith("Bearer ")
    assert timeout == 20
    return FakeResponse(json["domains"])


def main() -> int:
    assert customer_server_price_cents(795) == 954
    initialize_database()
    client = TestClient(app)
    plans = client.get("/v1/store/server-plans")
    assert plans.status_code == 200
    p1 = next(plan for plan in plans.json() if plan["sku"] == "provm-p1")
    assert p1["service_fee_usd"] == 1.59 and p1["usd_price"] == 9.54
    with patch("moonvpn_backend.domain_quotes.requests.post", side_effect=fake_post):
        options = cheapest_five("sample")
        assert len(options) == 5
        assert options == sorted(options, key=lambda option: (option.total_cents, option.name))
        assert options[0].service_cents == 150
        assert options[0].total_cents == 650
        selected = quote_selected("sample.com")
        assert selected.name == "sample.com"
        assert selected.public()["service_fee_usd"] == 1.5
        offered = client.get("/v1/store/domain-quotes", params={"name": "sample"})
        assert offered.status_code == 200 and len(offered.json()) == 5
        with patch("moonvpn_backend.main.ton_usd_price", return_value=2.0):
            order = client.post("/v1/store/orders", json={
                "product": "domain", "email": "buyer@example.test", "note": "",
                "domain_name": "sample.com",
            })
        assert order.status_code == 200, order.text
        assert order.json()["usd_price"] == 6.5
    print("domain pricing: ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
