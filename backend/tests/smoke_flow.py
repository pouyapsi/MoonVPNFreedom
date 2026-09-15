"""
End-to-end smoke test for the account, store and admin flow.

Run from `backend/` with a throwaway database:

    python -m tests.smoke_flow

Nothing here talks to the network: mail delivery is captured in memory and the
on-chain path is not exercised (that needs a real payment).
"""
from __future__ import annotations

import base64
import os
import sys
import tempfile
from pathlib import Path

WORKDIR = Path(tempfile.mkdtemp(prefix="moongate-smoke-"))
os.environ.setdefault("MOONVPN_MASTER_KEY", base64.urlsafe_b64encode(os.urandom(32)).decode())
os.environ.setdefault("MOONVPN_TOKEN_KEY", base64.urlsafe_b64encode(os.urandom(32)).decode())
os.environ.setdefault("MOONVPN_DEVICE_HASH_KEY", base64.urlsafe_b64encode(os.urandom(32)).decode())
os.environ["MOONGATE_DB_PATH"] = str(WORKDIR / "smoke.db")
os.environ["MOONGATE_RELEASE_DIR"] = str(WORKDIR / "releases")
os.environ["MOONVPN_PERMANENT_PLUS_EMAILS"] = "owner@example.test"

from fastapi.testclient import TestClient  # noqa: E402

from moonvpn_backend import mailer, payments  # noqa: E402
from moonvpn_backend.main import (  # noqa: E402
    app,
    db,
    grant_plus,
    hash_password,
    initialize_database,
    utc_now,
)

SENT: list[tuple[str, str]] = []
mailer.send_verification_code = lambda to, code: SENT.append((to, code))  # type: ignore[assignment]
mailer.send_order_reviewed = lambda to, approved, note="": SENT.append((to, f"review:{approved}"))  # type: ignore[assignment]

PASSWORD = "SmokeTestPassword1"
failures: list[str] = []


def check(label: str, condition: bool, detail: str = "") -> None:
    if condition:
        print(f"  ok   {label}")
    else:
        failures.append(f"{label} {detail}".strip())
        print(f"  FAIL {label} {detail}".strip())


def main() -> int:
    initialize_database()
    with db() as connection:
        now = utc_now().isoformat()
        connection.execute(
            """INSERT INTO users (id, email, username, password_hash, created_at, role, email_verified_at)
               VALUES ('owner-id', 'owner@example.test', 'owner', ?, ?, 'admin', ?)""",
            (hash_password(PASSWORD), now, now),
        )

    client = TestClient(app)

    print("health")
    check("service reports ok", client.get("/health").json()["status"] == "ok")

    print("registration returns no token")
    response = client.post("/v1/auth/register", json={
        "email": "buyer@example.test", "username": "buyer", "password": PASSWORD,
    })
    check("202/200 with verification_required", response.status_code == 200, str(response.status_code))
    body = response.json()
    check("no session token in the body", "token" not in body, str(sorted(body)))
    check("a code was mailed", len(SENT) == 1)

    print("login is refused before verification")
    refused = client.post("/v1/auth/login", json={"identifier": "buyer@example.test", "password": PASSWORD})
    # 412, not 403: the site tells "confirm your address" apart from "suspended"
    # by status alone, and turns the first into the code step.
    check("412 unverified", refused.status_code == 412, refused.text[:120])

    print("a wrong code is rejected")
    bad = client.post("/v1/auth/verify-email", json={"email": "buyer@example.test", "code": "000000"})
    check("400 wrong code", bad.status_code == 400, bad.text[:120])

    print("the mailed code verifies and returns a session")
    code = SENT[0][1]
    verified = client.post("/v1/auth/verify-email", json={"email": "buyer@example.test", "code": code})
    check("200 verified", verified.status_code == 200, verified.text[:200])
    buyer = verified.json()
    check("token issued", bool(buyer.get("token")))
    check("role is user", buyer.get("role") == "user", str(buyer.get("role")))
    buyer_auth = {"Authorization": f"Bearer {buyer['token']}"}

    print("the same code cannot be replayed")
    replay = client.post("/v1/auth/verify-email", json={"email": "buyer@example.test", "code": code})
    check("400 on replay", replay.status_code == 400, replay.text[:120])

    print("login now succeeds")
    signed_in = client.post("/v1/auth/login", json={"identifier": "buyer", "password": PASSWORD})
    check("200 signed in", signed_in.status_code == 200, signed_in.text[:120])

    print("payment methods hide what the account may not use")
    methods = client.get("/v1/store/payment-methods", headers=buyer_auth).json()
    ids = {method["id"] for method in methods}
    check("TON is offered by default", "ton" in ids, str(ids))
    check("card-to-card is hidden for a new account", "card-to-card" not in ids, str(ids))
    check("the inert gateway is hidden", "ir-gateway" not in ids, str(ids))

    print("admin endpoints reject a non-admin")
    check("403 on /v1/admin/stats", client.get("/v1/admin/stats", headers=buyer_auth).status_code == 403)
    check("401 without a token", client.get("/v1/admin/stats").status_code == 401)

    print("admin signs in and reads the dashboard")
    admin_login = client.post("/v1/auth/login", json={"identifier": "owner@example.test", "password": PASSWORD})
    check("200 admin signed in", admin_login.status_code == 200, admin_login.text[:200])
    admin = admin_login.json()
    check("role is admin", admin.get("role") == "admin", str(admin.get("role")))
    admin_auth = {"Authorization": f"Bearer {admin['token']}"}
    stats = client.get("/v1/admin/stats", headers=admin_auth).json()
    check("two accounts counted", stats["users_total"] == 2, str(stats["users_total"]))
    check("both verified", stats["users_verified"] == 2, str(stats["users_verified"]))

    print("admin enables card-to-card")
    blocked = client.post("/v1/admin/payment-methods/card-to-card", headers=admin_auth, json={"enabled": True})
    check("422 without a card number", blocked.status_code == 422, blocked.text[:140])
    enabled = client.post("/v1/admin/payment-methods/card-to-card", headers=admin_auth, json={
        "enabled": True, "address": "6037-9900-0000-0000", "instructions": "Deposit to the card above.",
    })
    check("200 enabled with a card number", enabled.status_code == 200, enabled.text[:200])
    gateway = client.post("/v1/admin/payment-methods/ir-gateway", headers=admin_auth, json={"enabled": True})
    check("409 for the credential-less gateway", gateway.status_code == 409, gateway.text[:140])

    print("card-to-card is still hidden until the tenure rule is met")
    ids = {m["id"] for m in client.get("/v1/store/payment-methods", headers=buyer_auth).json()}
    check("hidden at 0 days of Plus", "card-to-card" not in ids, str(ids))
    denied = client.post("/v1/store/plus-orders", headers=buyer_auth, json={"method_id": "card-to-card"})
    check("403 when ordering it anyway", denied.status_code == 403, denied.text[:140])

    print(f"back-dating the licence past {payments.CARD_MIN_PLUS_DAYS} days")
    with db() as connection:
        grant_plus(connection, buyer["user_id"], 30)
        old = (utc_now() - __import__("datetime").timedelta(days=payments.CARD_MIN_PLUS_DAYS + 5)).isoformat()
        connection.execute("UPDATE plus_licenses SET created_at=? WHERE id=?", (old, buyer["user_id"]))
    ids = {m["id"] for m in client.get("/v1/store/payment-methods", headers=buyer_auth).json()}
    check("card-to-card now offered", "card-to-card" in ids, str(ids))

    print("ordering by card and submitting the last four digits")
    order = client.post("/v1/store/plus-orders", headers=buyer_auth, json={"method_id": "card-to-card"})
    check("200 order created", order.status_code == 200, order.text[:200])
    order_body = order.json()
    check("card number returned to the buyer", order_body["address"].startswith("6037"), order_body["address"])
    check("receipt required", order_body["needs_receipt"] is True)

    short = client.post(f"/v1/store/orders/{order_body['id']}/receipt", headers=buyer_auth,
                        json={"card_last4": "12a4", "reference": "x"})
    check("422 for non-numeric digits", short.status_code == 422, short.text[:140])
    receipt = client.post(f"/v1/store/orders/{order_body['id']}/receipt", headers=buyer_auth,
                          json={"card_last4": "4321", "reference": "TRK-99001"})
    check("200 receipt accepted", receipt.status_code == 200, receipt.text[:200])
    check("status is awaiting_review", receipt.json()["status"] == "awaiting_review", receipt.json()["status"])

    print("another buyer cannot touch that order")
    client.post("/v1/auth/register", json={
        "email": "other@example.test", "username": "other", "password": PASSWORD,
    })
    other_code = SENT[-1][1]
    other = client.post("/v1/auth/verify-email", json={"email": "other@example.test", "code": other_code}).json()
    stolen = client.post(
        f"/v1/store/orders/{order_body['id']}/receipt",
        headers={"Authorization": f"Bearer {other['token']}"},
        json={"card_last4": "1111"},
    )
    check("404 for a foreign order", stolen.status_code == 404, stolen.text[:140])

    print("admin sees the order with the buyer's identity")
    orders = client.get("/v1/admin/orders", headers=admin_auth, params={"status_filter": "awaiting_review"}).json()
    check("one order awaiting review", len(orders) == 1, str(len(orders)))
    check("buyer email shown", orders[0]["email"] == "buyer@example.test", orders[0]["email"])
    check("username shown", orders[0]["username"] == "buyer", str(orders[0]["username"]))
    check("last four digits shown", orders[0]["card_last4"] == "4321", str(orders[0]["card_last4"]))

    print("admin approves and Plus is extended")
    before = client.get("/v1/admin/users", headers=admin_auth, params={"search": "buyer"}).json()[0]
    approved = client.post(f"/v1/admin/orders/{order_body['id']}/review", headers=admin_auth,
                           json={"approve": True, "note": "Deposit confirmed.", "plus_days": 30})
    check("200 approved", approved.status_code == 200, approved.text[:200])
    check("status is paid", approved.json()["status"] == "paid", approved.json()["status"])
    after = client.get("/v1/admin/users", headers=admin_auth, params={"search": "buyer"}).json()[0]
    check("expiry moved forward", after["plus_expires_at"] > before["plus_expires_at"],
          f"{before['plus_expires_at']} -> {after['plus_expires_at']}")
    check("buyer was emailed", any(entry[1].startswith("review:") for entry in SENT))

    print("admin user management")
    suspend = client.post(f"/v1/admin/users/{other['user_id']}", headers=admin_auth, json={"disabled": True})
    check("200 suspended", suspend.status_code == 200, suspend.text[:140])
    locked = client.post("/v1/auth/login", json={"identifier": "other@example.test", "password": PASSWORD})
    check("403 for a suspended account", locked.status_code == 403, locked.text[:140])
    self_demote = client.post(f"/v1/admin/users/{admin['user_id']}", headers=admin_auth, json={"role": "user"})
    check("409 on self-demotion", self_demote.status_code == 409, self_demote.text[:140])

    print("release upload and download")
    check("404 before anything is published", client.get("/v1/releases/current").status_code == 404)
    apk = b"PK\x03\x04" + b"\x00" * 2048
    upload = client.post(
        "/v1/admin/releases",
        headers=admin_auth,
        data={"version_name": "1.4.0", "version_code": "1400", "release_notes_fa": "نسخه تازه", "release_notes_en": "New build"},
        files={"file": ("MoonGate-1.4.0.apk", apk, "application/vnd.android.package-archive")},
    )
    check("200 uploaded", upload.status_code == 200, upload.text[:200])
    published = upload.json()
    check("size recorded", published["size_bytes"] == len(apk), str(published["size_bytes"]))
    check("sha256 recorded", len(published["sha256"]) == 64, published["sha256"])
    not_apk = client.post(
        "/v1/admin/releases",
        headers=admin_auth,
        data={"version_name": "1.4.1", "version_code": "1401"},
        files={"file": ("notes.txt", b"hello", "text/plain")},
    )
    check("422 for a non-apk name", not_apk.status_code == 422, not_apk.text[:140])
    anon_upload = client.post(
        "/v1/admin/releases",
        data={"version_name": "9.9.9", "version_code": "999"},
        files={"file": ("evil.apk", apk, "application/octet-stream")},
    )
    check("401 for an anonymous upload", anon_upload.status_code == 401, str(anon_upload.status_code))
    public = client.get("/v1/releases/current")
    check("200 public metadata", public.status_code == 200, public.text[:140])
    check("version matches", public.json()["version_name"] == "1.4.0", public.json()["version_name"])
    download = client.get(public.json()["download_url"])
    check("200 download", download.status_code == 200, str(download.status_code))
    check("bytes match", download.content == apk)

    print()
    if failures:
        print(f"{len(failures)} check(s) failed:")
        for failure in failures:
            print(f"  - {failure}")
        return 1
    print("all checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
