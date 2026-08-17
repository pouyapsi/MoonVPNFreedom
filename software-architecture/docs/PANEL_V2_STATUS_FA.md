# وضعیت Panel Automation V2

این فایل مرز میان «کد نوشته‌شده» و «کامل‌شده در محیط واقعی» را مشخص می‌کند.

| پنل | نصب/Backup/Verify | کشف API | ساخت Inbound و کاربر | وضعیت |
|---|---:|---:|---:|---|
| PasarGuard | موجود در پروژه | API عملیاتی | Core optimization عملیاتی | آمادهٔ تست یکپارچه |
| Marzban | Command profile + Adapter قدیمی | اضافه شد | نیازمند قرارداد OpenAPI نسخه نصب‌شده | در حال تکمیل |
| Marzneshin | Command profile + Adapter قدیمی | اضافه شد | نیازمند تست Marznode و API | در حال تکمیل |
| Sanaei 3x-ui | نصب non-interactive و OpenAPI discovery | اضافه شد | Adapter قبلی بخشی را انجام می‌دهد | نزدیک‌ترین گزینه بعدی |
| Hiddify | Guided install و API-key discovery | اضافه شد | نیازمند سرور اختصاصی و API v2 | در حال تکمیل |
| Remnawave | تولید فایل‌های پایه و Secretها | اضافه شد | نیازمند Domain/Env/Node contract | در حال تکمیل |
| Alireza x-ui | Guided install و discovery | اضافه شد | نیازمند pin نسخه و تست API | در حال تکمیل |

## ترتیب پیشنهادی پیاده‌سازی کامل

1. Sanaei 3x-ui
2. Marzban
3. Marzneshin
4. Alireza x-ui
5. Remnawave
6. Hiddify

دلیل این ترتیب، وجود API/Swagger قابل کشف و امکان تست خودکار روشن‌تر در گزینه‌های اول است.

## تعریف «تکمیل‌شده»

هر پنل فقط وقتی تکمیل‌شده محسوب می‌شود که این زنجیره با تست واقعی سبز باشد:

Preflight → Backup → Install → Admin → TLS → Inbound → Host → Test user →
Subscription/link → External connection test → Delete test user → Rollback test

اجرای موفق اسکریپت نصب به‌تنهایی کافی نیست.
