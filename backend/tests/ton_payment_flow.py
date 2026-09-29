"""Checks TON quoting, memo matching, settlement, and replay protection."""
from __future__ import annotations

import base64
import os
import tempfile
from pathlib import Path
from unittest.mock import patch

WORKDIR = Path(tempfile.mkdtemp(prefix="moongate-ton-payment-"))
os.environ["MOONVPN_MASTER_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_TOKEN_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_DEVICE_HASH_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONGATE_DB_PATH"] = str(WORKDIR / "test.db")
os.environ["MOONGATE_RELEASE_DIR"] = str(WORKDIR / "releases")
os.environ["MOONGATE_REQUIRE_EMAIL_VERIFICATION"] = "false"

from fastapi.testclient import TestClient  # noqa: E402

from moonvpn_backend.main import PLUS_PRICE_NANO_TON, app, initialize_database  # noqa: E402


def transaction(memo: str, amount: int, tx_hash: str = "paid-transaction-hash") -> dict:
    return {
        "transaction_id": {"hash": tx_hash},
        "in_msg": {"message": memo, "value": str(amount)},
        "description": {"aborted": False},
    }


def main() -> int:
    initialize_database()
    client = TestClient(app)
    account = client.post("/v1/auth/register", json={
        "email": "ton-buyer@example.test",
        "username": "ton_buyer",
        "password": "CustomerPassword1",
    }).json()
    headers = {"Authorization": f"Bearer {account['token']}"}

    with patch("moonvpn_backend.main.ton_usd_price", return_value=2.5):
        created = client.post(
            "/v1/store/plus-orders",
            headers=headers,
            json={"method_id": "ton"},
        )
    assert created.status_code == 200, created.text
    order = created.json()
    assert order["amount_nano_ton"] == PLUS_PRICE_NANO_TON
    assert order["amount_ton"] == 4
    assert order["usd_price"] == 10

    wrong = {"ok": True, "result": [transaction("WRONG-MEMO", PLUS_PRICE_NANO_TON)]}
    with patch("moonvpn_backend.main.requests.get") as request:
        request.return_value.raise_for_status.return_value = None
        request.return_value.json.return_value = wrong
        pending = client.post(
            f"/v1/store/plus-orders/{order['id']}/verify", headers=headers
        )
    assert pending.status_code == 200 and pending.json()["status"] == "pending"

    paid_payload = {
        "ok": True,
        "result": [transaction(order["memo"], PLUS_PRICE_NANO_TON)],
    }
    with patch("moonvpn_backend.main.requests.get") as request:
        request.return_value.raise_for_status.return_value = None
        request.return_value.json.return_value = paid_payload
        paid = client.post(
            f"/v1/store/plus-orders/{order['id']}/verify", headers=headers
        )
    assert paid.status_code == 200, paid.text
    assert paid.json()["status"] == "paid"

    repeated = client.post(
        f"/v1/store/plus-orders/{order['id']}/verify", headers=headers
    )
    assert repeated.status_code == 200 and repeated.json()["status"] == "paid"

    print("TON payment flow: ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
