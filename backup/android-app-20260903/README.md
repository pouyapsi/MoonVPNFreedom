# بکاپ برنامه اندروید — ۱۴۰۵/۰۶/۱۲ (2026-09-03)

این پوشه یک کپی دست‌نخورده از برنامه اندروید و تنظیمات ساخت آن است، پیش از هر تغییری
که برای سایت انجام شده. هیچ فایلی در `app/` اصلی تغییر نکرده است.

## محتویات

| مسیر در بکاپ | مبدأ |
| --- | --- |
| `src/` | `app/src/` — تمام کد Kotlin، منابع، و AndroidManifest |
| `app-build.gradle.kts` | `app/build.gradle.kts` |
| `proguard-rules.pro` | `app/proguard-rules.pro` |
| `root-build.gradle.kts` | `build.gradle.kts` |
| `settings.gradle.kts` | `settings.gradle.kts` |
| `gradle.properties` | `gradle.properties` |
| `gradle/` | `gradle/` (wrapper و version catalog) |

عمداً کپی نشده: `local.properties` (مسیر SDK روی این دستگاه)، `build/` (خروجی بیلد)،
و APKهای دیباگ در ریشه پروژه.

## بازگردانی

```bash
cd "F:/Users/Pouya/MoonVPNFreedom2"
rm -rf app/src && cp -r backup/android-app-20260903/src app/src
cp backup/android-app-20260903/app-build.gradle.kts app/build.gradle.kts
cp backup/android-app-20260903/root-build.gradle.kts build.gradle.kts
cp backup/android-app-20260903/settings.gradle.kts settings.gradle.kts
cp backup/android-app-20260903/gradle.properties gradle.properties
```

## کدهای نصب پنل — دست‌نخورده

بنا بر خواسته شما به این مسیرها به هیچ شکلی دست زده نشده و نخواهد شد:

- `app/src/main/java/com/moonvpn/freedom/` — کل منطق نصب و مدیریت پنل‌ها
  (3x-ui، Hiddify، PasarGuard، Marzban و بقیه)
- `app/src/main/assets/` — اسکریپت‌ها و قالب‌های نصب
- `app/build.gradle.kts` و تنظیمات Gradle

کار تازه اندروید (پشتیبانی از کد تأیید ایمیل و حذف ادمین هاردکدشده) در پوشه جداگانه
`app-web-auth/` انجام می‌شود و به‌صورت پچ قابل اعمال ارائه می‌گردد، نه ویرایش درجا.
