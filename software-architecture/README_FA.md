# افزونه Smart Path و Panel Automation برای MoonVPN Freedom

این پوشه به‌صورت Overlay ساخته شده است. آن را در ریشهٔ پروژهٔ `MoonVPNFreedom` کپی کنید.

## محدودهٔ این بسته

1. بررسی واقعی مسیر مستقیم دستگاه به سرور اصلی.
2. بررسی دو بخش مسیر Relay:
   - دستگاه به Relay
   - Relay به سرور اصلی
3. کشف پورت‌های واقعی Inbound پاسارگارد از فایل provisioning.
4. Benchmark قبل و بعد با Latency، Jitter، Packet loss و امتیاز پایداری.
5. Snapshot و Rollback خودکار تنظیمات Kernel.
6. فعال‌سازی کنترل‌شدهٔ BBR و `fq` فقط در صورت پشتیبانی Kernel.
7. تنظیم محافظه‌کارانهٔ Keepalive، MTU probing و صف‌های اتصال.
8. بهینه‌سازی `sockopt` در Coreهای پاسارگارد بدون حذف تنظیمات قبلی.
9. بازگردانی Core و Kernel در صورت افت نتیجه.
10. شروع معماری مستقل Panel Automation V2 برای:
    - Marzban
    - Marzneshin
    - Sanaei 3x-ui
    - Hiddify
    - Remnawave
    - Alireza x-ui

## نصب

فایل ZIP را مستقیماً در ریشهٔ پروژه Extract کنید؛ به‌طوری که پوشهٔ `app` این بسته با پوشهٔ `app` پروژه Merge شود، نه اینکه یک پوشهٔ اضافی دور آن ساخته شود.

در Windows PowerShell:

```powershell
.\install_overlay.ps1
```

یا در هر سیستم‌عامل:

```bash
python install_overlay.py
```

اسکریپت فقط دو اتصال کوچک و idempotent ایجاد می‌کند:

- افزودن Route جدید به `Navigation.kt`
- افزودن دکمهٔ «بررسی و بهینه‌سازی مسیر» به `SavedServersScreen.kt`

قبل از تغییر این دو فایل، نسخهٔ پشتیبان با پسوند `.moonvpn-smartpath.bak` ساخته می‌شود.
تمام فایل‌های منطقی دیگر جدید هستند و فایل قبلی را جایگزین نمی‌کنند.

سپس:

```bash
./gradlew assembleDebug
```

در Windows:

```powershell
.\gradlew.bat assembleDebug
```

## سیاست ایمنی

این بسته عمداً موارد زیر را خودکار نمی‌کند:

- تعویض Kernel یا نصب Kernel سفارشی
- تغییر MTU کارت شبکه بدون Path-MTU test پروتکل‌محور
- فعال‌سازی کورکورانهٔ TCP Fast Open
- فعال‌سازی MUX برای همهٔ کانفیگ‌ها
- ساخت Inbound جدید بدون دانستن نسخه و قرارداد API پنل
- حذف یا بازنویسی تنظیمات دستی کاربر
- بازکردن پورت حدسی در Firewall

این موارد ممکن است در شبکه‌های فیلترشده باعث افت یا قطع اتصال شوند.

## وضعیت پنل‌ها

پاسارگارد در این بسته Adapter عملیاتی برای Core optimization دارد.

برای پنل‌های دیگر، Command Catalog، Preflight، Backup، Verification و API-discovery اضافه شده است. این بخش پایهٔ پیاده‌سازی کامل است و تا وقتی قرارداد API همان نسخه روی یک سرور آزمایشی تأیید نشود، به‌صورت خودکار Inbound تولید نمی‌کند. جزئیات در:

- `docs/PANEL_V2_STATUS_FA.md`
- `docs/SPEC-2-SMART-PATH-AND-PANEL-AUTOMATION.md`

## اعتبارسنجی

نتیجهٔ کنترل‌های انجام‌شده و تست‌های ضروری محیط واقعی در `VALIDATION_REPORT_FA.md` ثبت شده است. این بسته بدون اجرای `assembleDebug` و تست روی VPS آزمایشی نباید وارد Release شود.
