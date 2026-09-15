# MoonGate Turkey Backend Restore Pack

این پوشه فقط فایل‌های لازم برای برگرداندن Backend مستقل MoonGate روی سرور ترکیه را نگه می‌دارد. هیچ Secret، رمز، کلید، دیتابیس یا فایل محیطی واقعی داخل این پوشه نیست.

## Included Files

- `moonvpn_backend/`: کد FastAPI بک‌اند.
- `requirements.txt`: وابستگی‌های Python.
- `moonvpn-backend.service`: سرویس systemd برای اجرای Backend روی `127.0.0.1:9080`.
- `deploy/configure_haproxy.py`: تنظیم مسیر HTTPS دامنه `moongate.digshop.org`.
- `deploy/reload_haproxy.sh`: ساخت فایل PEM و reload امن HAProxy.
- `deploy/install_nginx_backend.sh`: نصب Backend روی سرور Ubuntu/nginx و صدور گواهی `moongate.digshop.org`.
- `deploy/install_static_website.sh`: انتشار خروجی `website/dist` روی همان دامنه و نگه‌داشتن API در `/v1` و `/health`.
- `android-config/Constants.kt`: مرجع آدرس Backend داخل برنامه اندروید.
- `BACKEND_README.md`: توضیح اصلی بک‌اند.

## Required Server Secrets

روی سرور باید فایل `/etc/moongate-backend/backend.env` با دسترسی `0600` ساخته شود. مقدارهای واقعی نباید داخل پروژه یا APK ذخیره شوند.

Required variables:

```env
MOONVPN_MASTER_KEY=
MOONVPN_TOKEN_KEY=
MOONVPN_DEVICE_HASH_KEY=
MOONVPN_TON_WALLET=
MOONVPN_PERMANENT_PLUS_EMAILS=pashaie.pouya@gmail.com
MOONVPN_DB_PATH=/var/lib/moongate-backend/moongate.db
```

بعد از اینکه SSH سرور Rebuild شده آماده شد، همین بسته می‌تواند مبنای انتقال دوباره فایل‌ها به `/opt/moongate-backend` و فعال‌سازی سرویس باشد.
