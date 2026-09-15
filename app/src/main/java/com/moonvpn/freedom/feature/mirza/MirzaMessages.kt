package com.moonvpn.freedom.feature.mirza

import com.moonvpn.freedom.localization.localText

fun mirzaMessage(result: MirzaResult): String {
    if (result.state == "ready") return localText("بررسی اولیه موفق بود؛ ربات: @${result.bot}", "Preflight passed; bot: @${result.bot}")
    if (result.state == "running") return localText(
        if (result.stage == "verify") "در حال بررسی HTTPS، ادمین و اتصال تلگرام…" else "نصب روی سرور در جریان است؛ قطع برنامه نصب را متوقف نمی‌کند…",
        if (result.stage == "verify") "Verifying HTTPS, admin and Telegram…" else "Installation is running on the server and survives app disconnection…")
    if (result.state == "complete") return localText("نصب و بررسی فنی موفق بود. با حساب ادمین /start بفرستید؛ سپس پنل، محصولات و روش پرداخت را داخل میرزا تنظیم و خرید آزمایشی انجام دهید.",
        "Installation and technical checks passed. Send /start as admin, then configure panels, products and payments in Mirza and test a purchase.")
    val message = when (result.code) {
        "PLUS_REQUIRED" -> "این قابلیت به پلاس فعال نیاز دارد." to "An active Plus account is required."
        "SERVER_IP" -> "آی‌پی IPv4 سرور مخصوص ربات را وارد کنید." to "Enter the dedicated bot server IPv4 address."
        "SSH_PORT", "SSH_PASSWORD", "ROOT_REQUIRED" -> "پورت و رمز SSH کاربر root را بررسی کنید." to "Check the root SSH port and password."
        "SSH_OR_RUNTIME" -> "اتصال SSH یا اجرای Python روی سرور کامل نشد؛ IP، پورت، رمز root و دسترسی شبکه را بررسی کنید." to "SSH connection or remote Python execution did not complete; check the IP, port, root password and network access."
        "TOKEN_FORMAT", "TELEGRAM_GETME", "BOT_IDENTITY" -> "توکن معتبر BotFather و دسترسی سرور به تلگرام را بررسی کنید." to "Check the BotFather token and server access to Telegram."
        "ADMIN_ID", "ADMIN_START", "TELEGRAM_GETCHAT" -> "شناسهٔ عددی شخص ادمین را وارد کنید؛ ابتدا همان شخص در ربات /start بفرستد." to "Enter the admin personal numeric ID; that person must first send /start to the bot."
        "DOMAIN", "DNS_MISMATCH", "PUBLIC_DOMAIN" -> "دامنهٔ اختصاصی و رکوردهای A/AAAA باید مستقیم به همین سرور اشاره کنند؛ پروکسی DNS خاموش باشد." to "The dedicated domain A/AAAA records must point directly to this server; disable DNS proxying."
        "PANEL_CONFLICT", "CLEAN_SERVER_REQUIRED", "CONTAINERS_PRESENT", "PORT_CONFLICT", "UNMANAGED_INSTALL" -> "این سرور خالی نیست؛ برای حفظ پنل و داده‌ها نصب متوقف شد. از سرور تازه استفاده کنید." to "This server is not clean. Installation was blocked to preserve panels and data. Use a fresh server."
        "UBUNTU_REQUIRED", "SYSTEMD_REQUIRED", "TOOLS_REQUIRED", "PREFLIGHT_UNAVAILABLE" -> "سرور تازه Ubuntu 22.04 یا 24.04 با Python3، curl و systemd لازم است." to "Use fresh Ubuntu 22.04 or 24.04 with Python3, curl and systemd."
        "MEMORY", "DISK_SPACE" -> "حداقل ۱ گیگابایت RAM و ۳ گیگابایت فضای آزاد لازم است." to "At least 1 GB RAM and 3 GB free disk are required."
        "INPUT_CHANGED" -> "اطلاعات با نصب قبلی متفاوت است؛ برای ادامه همان توکن، ادمین و دامنه را وارد کنید." to "Resume requires the same token, admin and domain as the original installation."
        "EXISTING_WEBHOOK" -> "این ربات از قبل به سرویس دیگری متصل است؛ ربات جدید انتخاب کنید." to "This bot already has a webhook. Choose a new bot to avoid replacing another service."
        "INSTALLER_HASH", "INSTALLER_CONTRACT", "INSTALLER_SYNTAX" -> "نسخهٔ نصب‌کننده قابل تأیید نیست؛ نصب متوقف شد و نیاز به بررسی دارد." to "The reviewed installer could not be verified. Installation stopped for review."
        "COMPOSER_ENV", "COMPOSER_DEPENDENCIES" -> "نصب در مرحله وابستگی‌های PHP/Composer متوقف شد؛ برنامه محیط امن Composer را بازسازی می‌کند و با همان اطلاعات قابل ادامه است." to "Installation stopped at PHP/Composer dependencies; the app rebuilds the safe Composer environment and can resume with the same details."
        "INSTALL_NETWORK" -> "سرور هنگام دریافت فایل‌های نصب دسترسی پایدار اینترنت یا DNS نداشت؛ با همان اطلاعات دوباره ادامه دهید." to "The server lost Internet or DNS access while downloading installation files; resume with the same details."
        "INSTALLER_INTERACTION" -> "نصب‌کننده به ورودی پیش‌بینی‌نشده نیاز داشت و برای جلوگیری از پاسخ خودکار ناامن متوقف شد." to "The installer requested unexpected input and stopped instead of answering it unsafely."
        "INSTALLER_FAILED" -> "نصب‌کننده در یک مرحله داخلی متوقف شد؛ مراحل کامل‌شده حفظ شده‌اند و با همین اطلاعات دوباره ادامه می‌یابد." to "The installer stopped at an internal step; completed stages are preserved and it can resume with these details."
        "JOB_START", "JOB_INTERRUPTED" -> "job نصب شروع نشد یا متوقف شده است؛ برنامه با همین اطلاعات می‌تواند آن را دوباره و به‌صورت جداشده ادامه دهد." to "The installation job did not start or was interrupted; the app can resume it as a detached job with the same details."
        "REMOTE_CHECK_FAILED" -> "پاسخ امن بررسی سرور معتبر نبود؛ برنامه هیچ نتیجه موفقی ثبت نکرد. دوباره بررسی یا ادامه نصب را اجرا کنید." to "The secure server-check response was invalid; the app recorded no success. Run check or resume again."
        "JOB_NOT_FOUND" -> "نصب ذخیره‌شده‌ای برای این اطلاعات پیدا نشد." to "No saved installation matches these details."
        "HTTPS_FAILED", "WEBHOOK_MISMATCH", "WEBHOOK_CERTIFICATE", "WEBHOOK_DELIVERY", "TELEGRAM_GETWEBHOOKINFO" -> "HTTPS یا وب‌هوک تلگرام تأیید نشد؛ DNS، پورت‌های ۸۰/۴۴۳ و دسترسی تلگرام را بررسی کنید." to "HTTPS or Telegram webhook verification failed. Check DNS, ports 80/443 and Telegram connectivity."
        "ADMIN_CONFIG", "BOT_FILES", "WEB_INSTALLER_PRESENT", "APACHE_INACTIVE", "MYSQL_INACTIVE", "CRON_INACTIVE" -> "فایل‌ها، سرویس‌ها یا تنظیم ادمین کامل تأیید نشد؛ نصب را با همان اطلاعات ادامه دهید." to "Files, services or admin configuration could not be verified; resume with the same details."
        else -> "عملیات کامل نشد؛ وضعیت سرور را بررسی و با همان اطلاعات ادامه دهید. جزئیات نصب فقط در لاگ خصوصی سرور نگهداری می‌شود." to "The operation did not finish. Check status and resume with the same details. Detailed logs stay private on the server."
    }
    // No remote free-form output: a future upstream error cannot leak a token into the UI.
    return localText(message.first, message.second)
}
