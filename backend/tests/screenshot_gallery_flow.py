"""Admin screenshot upload, public gallery, file delivery, and deletion."""
from __future__ import annotations

import base64
import os
import tempfile
from pathlib import Path


WORKDIR = Path(tempfile.mkdtemp(prefix="moongate-screenshots-"))
os.environ["MOONVPN_MASTER_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_TOKEN_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONVPN_DEVICE_HASH_KEY"] = base64.urlsafe_b64encode(os.urandom(32)).decode()
os.environ["MOONGATE_DB_PATH"] = str(WORKDIR / "gallery.db")
os.environ["MOONGATE_RELEASE_DIR"] = str(WORKDIR / "releases")
os.environ["MOONGATE_SCREENSHOT_DIR"] = str(WORKDIR / "screenshots")

from fastapi.testclient import TestClient  # noqa: E402

from moonvpn_backend.main import app, db, hash_password, initialize_database, utc_now  # noqa: E402


def main() -> int:
    initialize_database()
    password = "GalleryTestPassword1"
    now = utc_now().isoformat()
    with db() as connection:
        connection.execute(
            """INSERT INTO users
               (id, email, username, password_hash, created_at, role, email_verified_at)
               VALUES ('gallery-admin', 'gallery@example.test', 'gallery-admin', ?, ?, 'admin', ?)""",
            (hash_password(password), now, now),
        )

    client = TestClient(app)
    login = client.post(
        "/v1/auth/login",
        json={"identifier": "gallery@example.test", "password": password},
    )
    assert login.status_code == 200, login.text
    headers = {"Authorization": f"Bearer {login.json()['token']}"}

    assert client.get("/v1/screenshots").json() == []
    png = b"\x89PNG\r\n\x1a\n" + b"gallery-test"
    uploaded = client.post(
        "/v1/admin/screenshots",
        headers=headers,
        data={"alt_fa": "صفحه اصلی برنامه", "alt_en": "Application home screen", "sort_order": "2"},
        files={"file": ("home.png", png, "image/png")},
    )
    assert uploaded.status_code == 200, uploaded.text
    item = uploaded.json()
    assert item["alt_fa"] == "صفحه اصلی برنامه"
    assert item["sort_order"] == 2

    public = client.get("/v1/screenshots")
    assert public.status_code == 200
    assert [row["id"] for row in public.json()] == [item["id"]]
    image = client.get(item["image_url"])
    assert image.status_code == 200
    assert image.headers["content-type"].startswith("image/png")
    assert image.content == png

    deleted = client.delete(f"/v1/admin/screenshots/{item['id']}", headers=headers)
    assert deleted.status_code == 204
    assert client.get("/v1/screenshots").json() == []
    assert client.get(item["image_url"]).status_code == 404
    print("screenshot gallery flow: ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
