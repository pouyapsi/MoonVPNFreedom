# گزارش اعتبارسنجی بسته

تاریخ بررسی: 2026-08-04

## بررسی‌های انجام‌شده

- تمام فایل‌های Kotlin از نظر بسته‌شدن رشته‌ها، Commentها و پرانتزها/آکولادها اسکن شدند.
- `install_overlay.py` با Python کامپایل نحوی شد.
- ۲۷ قطعه فرمان Shell با `bash -n` از نظر Syntax بررسی شدند.
- کدهای Python تعبیه‌شده در Probe و PasarGuard optimizer استخراج و از نظر Syntax بررسی شدند.
- نصب‌کننده روی نمونهٔ هم‌شکل با `Navigation.kt` و `SavedServersScreen.kt` فعلی دو بار اجرا شد و اجرای دوم تغییری تکراری ایجاد نکرد.
- مسیرهای فایل‌ها با packageهای پروژه و مدل فعلی `ServerInfo` تطبیق داده شدند.
- Snapshot و Rollback برای Kernel و Coreهای PasarGuard در مسیرهای محدود و اعتبارسنجی‌شده قرار دارند.

## محدودیت اعتبارسنجی

Build کامل `assembleDebug` در محیط تولید این بسته اجرا نشد، چون Checkout کامل پروژه و وابستگی‌های Gradle در این محیط در دسترس نبود. پس از کپی بسته، Build باید روی نسخهٔ محلی پروژه اجرا شود.

## تست‌های الزامی روی سرور آزمایشی

1. PasarGuard بدون Relay؛ تأیید Snapshot، BBR/fq، Core API و Rollback.
2. PasarGuard با Relay و پورت‌های Forward یکسان؛ مقایسهٔ سه بخش مسیر.
3. ایجاد افت مصنوعی پس از تغییر و تأیید Rollback خودکار.
4. سروری که BBR یا `sch_fq` ندارد؛ تأیید عدم شکست و عدم اجبار.
5. Inboundهای TCP و UDP در کنار هم؛ تأیید عدم افزودن sockopt TCP به Hysteria/WireGuard.
6. Android API 23 و API 36.
7. قطع SSH در میانهٔ عملیات و بررسی قابل‌تکرار بودن اجرای بعدی.

## محدودیت امنیتی موجود در پروژهٔ پایه

`SshCommandExecutor` فعلی Host Key را با `StrictHostKeyChecking=no` می‌پذیرد. این بسته فایل قبلی را تغییر نمی‌دهد، اما قبل از انتشار عمومی باید Fingerprint سرور در اولین اتصال ثبت و در اتصال‌های بعدی Pin شود.
