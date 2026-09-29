"""
Persian user-facing strings.

Every string the bot sends lives here, so the tone stays consistent and a wording
fix is one edit. Formal register throughout, matching the website.

Placeholders are `{name}` style and are filled with `.format()` at the call site.
Values interpolated into a message are escaped by `telegram.esc()` *before* they
reach `.format()`, never after — escaping the whole formatted string would eat
the intentional `<b>` tags in these templates.
"""
from __future__ import annotations

# ---------------------------------------------------------------- digits

_FA_DIGITS = "۰۱۲۳۴۵۶۷۸۹"


def fa_digits(value: object) -> str:
    """Rewrites ASCII digits as Persian ones for display only."""
    return "".join(_FA_DIGITS[int(char)] if char.isdigit() else char for char in str(value))


def money(cents: int) -> str:
    return fa_digits(f"{cents / 100:,.2f}") + " دلار"


def ton_amount(nano: int) -> str:
    return fa_digits(f"{nano / 1_000_000_000:.4f}".rstrip("0").rstrip(".") or "0")


# ---------------------------------------------------------------- menus

START = (
    "<b>فروشگاه MoonGate</b>\n\n"
    "از این ربات می‌توانید اشتراک فیلترشکن، اکانت Plus برنامه MoonGate و اعتبار "
    "هوش مصنوعی Claude بخرید.\n\n"
    "پرداخت با ارز دیجیتال (TON) بی‌درنگ و بدون بررسی دستی تأیید می‌شود."
)

MENU_SHOP = "🛍 خرید"
MENU_ACCOUNT = "👤 حساب من"
MENU_AI = "🤖 هوش مصنوعی"
MENU_HELP = "❓ راهنما"
MENU_ADMIN = "🛠 مدیریت"

HELP = (
    "<b>راهنما</b>\n\n"
    "🛍 <b>خرید</b> — انتخاب محصول، سپس انتخاب روش پرداخت.\n"
    "👤 <b>حساب من</b> — سفارش‌ها، اعتبار هوش مصنوعی و نشانی ایمیل MoonGate شما.\n"
    "🤖 <b>هوش مصنوعی</b> — پرسش از Claude با دستور <code>/ask</code>.\n\n"
    "<b>پرداخت با ارز دیجیتال</b>\n"
    "مبلغ و یک شناسه (memo) به شما داده می‌شود. هر دو را دقیق وارد کنید؛ "
    "شناسه است که پرداخت شما را به سفارشتان وصل می‌کند. پس از واریز دکمه "
    "«پرداخت کردم» را بزنید.\n\n"
    "<b>پرداخت کارت به کارت</b>\n"
    "پس از واریز، <b>چهار رقم آخر کارت خودتان</b> را وارد می‌کنید و سفارش برای "
    "بررسی مدیر ثبت می‌شود.\n\n"
    "هیچ‌گاه رمز کارت، CVV2 یا رمز پویا از شما پرسیده نمی‌شود."
)

# ---------------------------------------------------------------- shop

SHOP_PICK_KIND = "<b>چه چیزی می‌خواهید؟</b>"
SHOP_EMPTY = "در حال حاضر محصولی برای فروش موجود نیست."
SHOP_PICK_PRODUCT = "<b>{kind}</b>\n\nیک گزینه را انتخاب کنید:"

# Keys are products.KINDS. Kept here rather than beside the catalogue so every
# Persian label the buyer sees is in one file.
KIND_LABELS_FA: dict[str, str] = {
    "vpn": "فیلترشکن",
    "moongate": "اکانت MoonGate",
    "ai": "اعتبار هوش مصنوعی",
}

PRODUCT_DETAIL = (
    "<b>{title}</b>\n\n"
    "{description}\n\n"
    "قیمت: <b>{price}</b>{duration}{credits}"
)
PRODUCT_DURATION = "\nمدت: {days} روز"
PRODUCT_CREDITS = "\nاعتبار: {credits}"

PICK_METHOD = (
    "<b>{title}</b>\n"
    "قیمت: <b>{price}</b>\n\n"
    "روش پرداخت را انتخاب کنید:"
)
NO_METHODS = (
    "هنوز هیچ روش پرداختی فعال نشده است. لطفاً کمی بعد دوباره تلاش کنید."
)

METHOD_LABELS = {
    "ton": "TON (گرام) — تأیید خودکار",
    "usdt-trc20": "USDT — شبکه TRC20",
    "usdt-bep20": "USDT — شبکه BEP20",
    "usdt-ton": "USDT — شبکه TON",
    "btc": "بیت‌کوین",
    "trx": "ترون (TRX)",
    "stars": "Telegram Stars",
    "card-to-card": "کارت به کارت",
    "perfect-money": "پرفکت مانی",
    "rial-gateway": "درگاه ریالی",
}

# ---------------------------------------------------------------- orders

ORDER_ONCHAIN = (
    "<b>سفارش ثبت شد</b>\n\n"
    "{title}\n"
    "مبلغ: <b>{amount} {ticker}</b>  ({price})\n\n"
    "نشانی مقصد:\n<code>{address}</code>\n\n"
    "شناسه پرداخت (memo):\n<code>{memo}</code>\n\n"
    "⚠️ <b>شناسه را حتماً در فیلد memo یا comment وارد کنید.</b> بدون آن پرداخت "
    "شما به سفارشتان وصل نمی‌شود.\n\n"
    "این سفارش تا <b>{minutes} دقیقه</b> دیگر معتبر است. پس از واریز دکمه زیر را بزنید."
)

ORDER_ONCHAIN_MANUAL_NOTE = (
    "\n\nاین شبکه به‌صورت خودکار بررسی نمی‌شود؛ پس از واریز، شناسه تراکنش "
    "(hash) را ارسال کنید تا مدیر تأیید کند."
)

ORDER_MANUAL = (
    "<b>سفارش ثبت شد</b>\n\n"
    "{title}\n"
    "مبلغ: <b>{price}</b>\n\n"
    "{instructions}\n\n"
    "شناسه سفارش: <code>{memo}</code>\n\n"
    "پس از واریز، دکمه زیر را بزنید و <b>چهار رقم آخر کارت خودتان</b> را وارد کنید."
)

ORDER_MANUAL_GENERIC = (
    "پس از واریز، دکمه زیر را بزنید و شماره پیگیری یا شناسه تراکنش را ارسال کنید."
)

PAY_ADDRESS_LINE = "نشانی/شماره مقصد:\n<code>{address}</code>"

BTN_PAID = "پرداخت کردم"
BTN_CHECK = "بررسی پرداخت"
BTN_CANCEL = "لغو سفارش"
BTN_BACK = "بازگشت"

ASK_CARD_LAST4 = (
    "<b>چهار رقم آخر کارتی که با آن واریز کردید</b> را بفرستید (فقط چهار رقم).\n\n"
    "هیچ‌گاه شماره کامل کارت، رمز یا CVV2 را ارسال نکنید."
)
ASK_REFERENCE = "شماره پیگیری یا شناسه تراکنش را بفرستید."
ASK_TX_HASH = "شناسه تراکنش (hash) را بفرستید."

BAD_CARD_LAST4 = "باید دقیقاً چهار رقم باشد. دوباره بفرستید."
BAD_REFERENCE = "شناسه واردشده معتبر نیست. دوباره بفرستید."

SUBMITTED_FOR_REVIEW = (
    "✅ اطلاعات شما ثبت شد. سفارش در نوبت بررسی مدیر است و نتیجه همین‌جا اعلام می‌شود."
)

CHECKING = "در حال بررسی زنجیره… چند لحظه صبر کنید."
NOT_FOUND_YET = (
    "پرداختی با این شناسه پیدا نشد.\n\n"
    "اگر همین حالا واریز کرده‌اید، یک دقیقه دیگر دوباره بررسی کنید. اگر شناسه "
    "(memo) را وارد نکرده‌اید، با پشتیبانی تماس بگیرید."
)
ORDER_EXPIRED = "این سفارش منقضی شده است. لطفاً سفارش تازه ثبت کنید."
ORDER_CANCELLED = "سفارش لغو شد."
ORDER_ALREADY_OPEN = (
    "یک سفارش باز دارید. ابتدا آن را کامل کنید یا لغو کنید."
)
ORDER_NOT_YOURS = "این سفارش به حساب شما مربوط نیست."

PAID_OK = "✅ پرداخت تأیید شد."
CHAIN_UNAVAILABLE = "بررسی زنجیره در حال حاضر ممکن نیست. کمی بعد دوباره تلاش کنید."
RATE_UNAVAILABLE = "نرخ ارز در حال حاضر در دسترس نیست. کمی بعد دوباره تلاش کنید."

# ---------------------------------------------------------------- delivery

DELIVER_VPN = (
    "<b>اشتراک شما آماده است</b>\n\n{payload}\n\n"
    "این پیام را نگه دارید."
)
DELIVER_VPN_PANEL = (
    "<b>اشتراک شما آماده است</b>\n\n"
    "مدت: <b>{days} روز</b>  |  حجم: <b>{traffic}</b>\n"
    "اعتبار تا: <b>{expires}</b>\n\n"
    "<b>لینک اشتراک</b>\n<code>{payload}</code>\n\n"
    "این لینک را در برنامه MoonGate یا هر کلاینت دیگری وارد کنید. "
    "این پیام را نگه دارید."
)
DELIVER_VPN_PENDING = (
    "پرداخت تأیید شد. اشتراک شما تا دقایقی دیگر توسط مدیر ارسال می‌شود."
)

TRAFFIC_UNLIMITED = "نامحدود"
TRAFFIC_GB = "{gb} گیگابایت"
DELIVER_AI = (
    "<b>{credits} اعتبار به حساب شما افزوده شد</b>\n\n"
    "موجودی فعلی: <b>{balance}</b>\n\n"
    "برای پرسش: <code>/ask سؤال شما</code>"
)
DELIVER_MOONGATE_OK = (
    "<b>Plus فعال شد</b>\n\n"
    "روی حساب <code>{email}</code> فعال است تا: <b>{expires}</b>\n\n"
    "در برنامه MoonGate با همین ایمیل وارد شوید."
)
DELIVER_MOONGATE_MANUAL = (
    "پرداخت تأیید شد. فعال‌سازی Plus روی حساب <code>{email}</code> در نوبت "
    "بررسی مدیر است."
)

ASK_MOONGATE_EMAIL = (
    "نشانی ایمیل حساب MoonGate خود را بفرستید.\n\n"
    "همان ایمیلی که در برنامه یا سایت با آن ثبت‌نام کرده‌اید. اگر حساب ندارید، "
    "ابتدا در برنامه ثبت‌نام کنید."
)
BAD_EMAIL = "نشانی ایمیل معتبر نیست. دوباره بفرستید."
EMAIL_SAVED = "ایمیل ثبت شد: <code>{email}</code>"
MOONGATE_UNKNOWN_EMAIL = (
    "حسابی با این ایمیل در MoonGate پیدا نشد. ابتدا در برنامه ثبت‌نام کنید، سپس "
    "دوباره تلاش کنید."
)

# ---------------------------------------------------------------- account

ACCOUNT = (
    "<b>حساب شما</b>\n\n"
    "شناسه: <code>{telegram_id}</code>\n"
    "ایمیل MoonGate: {email}\n"
    "اعتبار هوش مصنوعی: <b>{credits}</b>\n"
    "سفارش‌ها: {orders}\n"
    "عضویت از: {created}"
)
ACCOUNT_NO_EMAIL = "<i>ثبت نشده</i>"
LINK_ACCOUNT_HELP = (
    "برای اتصال امن، وارد حساب خود در سایت MoonGate شوید، در بخش «اتصال تلگرام» "
    "یک کد بسازید و سپس این دستور را بفرستید:\n<code>/link CODE</code>"
)
LINK_ACCOUNT_INVALID = "کد اتصال معتبر نیست یا زمان آن تمام شده است. از سایت کد تازه بسازید."
LINK_ACCOUNT_UNAVAILABLE = "اتصال حساب در حال حاضر در دسترس نیست. کمی بعد دوباره تلاش کنید."
LINK_ACCOUNT_OK = "✅ این تلگرام به حساب <code>{email}</code> متصل شد."
ORDERS_EMPTY = "هنوز سفارشی ثبت نکرده‌اید."
ORDERS_TITLE = "<b>سفارش‌های شما</b>"
ORDER_LINE = "{icon} {title} — {price} — {status}\n<code>{memo}</code>  ({date})"

STATUS_LABELS = {
    "pending": "در انتظار پرداخت",
    "awaiting_review": "در انتظار بررسی",
    "paid": "پرداخت‌شده",
    "delivered": "تحویل شد",
    "rejected": "رد شد",
    "expired": "منقضی",
    "cancelled": "لغو شد",
}
STATUS_ICONS = {
    "pending": "⏳",
    "awaiting_review": "🔎",
    "paid": "💚",
    "delivered": "✅",
    "rejected": "❌",
    "expired": "⌛",
    "cancelled": "🚫",
}

# ---------------------------------------------------------------- AI

AI_INTRO = (
    "<b>هوش مصنوعی Claude</b>\n\n"
    "موجودی شما: <b>{credits}</b> اعتبار\n\n"
    "برای پرسیدن: <code>/ask سؤال شما</code>\n"
    "هر {size} توکن برابر یک اعتبار است."
)
AI_NO_CREDITS = (
    "اعتبار شما کافی نیست.\n\n"
    "از بخش «خرید» می‌توانید اعتبار هوش مصنوعی تهیه کنید."
)
AI_ASK_USAGE = "سؤال را بعد از دستور بنویسید. نمونه:\n<code>/ask یک تابع پایتون برای مرتب‌سازی بنویس</code>"
AI_THINKING = "در حال پردازش…"
AI_UNAVAILABLE = "سرویس هوش مصنوعی در حال حاضر در دسترس نیست."
AI_NOT_CONFIGURED = "سرویس هوش مصنوعی روی این سرور تنظیم نشده است."
AI_FOOTER = "\n\n— <i>{used} اعتبار مصرف شد، {left} باقی مانده.</i>"
AI_TOO_LONG = "سؤال بیش از حد بلند است. کوتاه‌ترش کنید."

# ---------------------------------------------------------------- admin

ADMIN_MENU = (
    "<b>پنل مدیریت</b>\n\n"
    "کاربران: <b>{users}</b>  |  مسدود: <b>{blocked}</b>\n"
    "سفارش‌ها: <b>{orders}</b>  |  در انتظار بررسی: <b>{review}</b>\n"
    "درآمد تأییدشده: <b>{revenue}</b>\n"
    "محصولات فعال: <b>{products}</b>"
)
ADMIN_ONLY = "این بخش فقط برای مدیر است."
BLOCKED_NOTICE = "دسترسی شما به این ربات بسته شده است."

ADMIN_BTN_PRODUCTS = "📦 محصولات"
ADMIN_BTN_ORDERS = "🧾 سفارش‌های در انتظار"
ADMIN_BTN_USERS = "👥 کاربران"
ADMIN_BTN_METHODS = "💳 روش‌های پرداخت"
ADMIN_BTN_PANELS = "🖧 پنل‌های فیلترشکن"
ADMIN_BTN_BROADCAST = "📣 پیام همگانی"
ADMIN_BTN_STATS = "📊 آمار"

# ---- panels ----

ADMIN_PANELS_TITLE = (
    "<b>پنل‌های فیلترشکن</b>\n\n"
    "اشتراک خریدار پس از پرداخت روی این پنل‌ها ساخته می‌شود؛ مدت و حجم از "
    "تنظیمات محصول خوانده می‌شود."
)
ADMIN_PANELS_EMPTY = (
    "<b>پنل‌های فیلترشکن</b>\n\n"
    "هیچ پنلی ثبت نشده است. تا زمانی که پنلی اضافه نشود، اشتراک فیلترشکن باید "
    "دستی تحویل داده شود.\n\n"
    "پنل مرزبان، پاسارگارد یا 3x-ui را می‌توانید اضافه کنید."
)
ADMIN_PANEL_DETAIL = (
    "<b>{label}</b>\n"
    "<code>{id}</code>\n\n"
    "نوع: {kind}\n"
    "نشانی: <code>{base_url}</code>\n"
    "نام کاربری: <code>{username}</code>\n"
    "بررسی گواهی TLS: {tls}\n"
    "وضعیت: {state}\n"
    "آخرین اتصال موفق: {last_ok}\n"
    "{error}"
)
ADMIN_PANEL_ERROR_LINE = "آخرین خطا: <code>{error}</code>\n"
ADMIN_PANEL_NEVER = "—"
ADMIN_PANEL_TLS_ON = "روشن ✅"
ADMIN_PANEL_TLS_OFF = "خاموش (گواهی خودامضا) ⚠️"

ADMIN_BTN_ADD_PANEL = "➕ پنل تازه"
ADMIN_BTN_TEST_PANEL = "🔌 آزمایش اتصال"
ADMIN_BTN_PANEL_TLS = "بررسی گواهی TLS"
ADMIN_BTN_PANEL_PASSWORD = "🔑 رمز تازه"

ADMIN_PANEL_NEW_PICK_KIND = (
    "<b>پنل تازه</b>\n\n"
    "نوع پنل را انتخاب کنید. اگر پنل را با برنامه MoonGate نصب کرده‌اید، همان "
    "نوع را انتخاب کنید."
)
ADMIN_PANEL_ASK_URL = (
    "نشانی پنل را با http:// یا https:// بفرستید.\n\n"
    "نمونه مرزبان: <code>https://panel.example.com</code>\n"
    "نمونه 3x-ui: <code>https://panel.example.com:2053/mypath</code>\n\n"
    "برای 3x-ui اگر مسیر پایه (web base path) دارید، آن را هم بنویسید."
)
ADMIN_PANEL_ASK_USERNAME = "نام کاربری مدیر پنل را بفرستید:"
ADMIN_PANEL_ASK_PASSWORD = (
    "رمز مدیر پنل را بفرستید.\n\n"
    "رمز رمزنگاری‌شده ذخیره می‌شود و پس از ثبت، پیام شما پاک می‌شود."
)
ADMIN_PANEL_BAD_URL = "نشانی باید با http:// یا https:// شروع شود. دوباره بفرستید."
ADMIN_PANEL_TESTING = "در حال اتصال به پنل…"
ADMIN_PANEL_ADDED = (
    "✅ پنل ثبت شد: <code>{id}</code>\n\n"
    "نتیجه آزمایش اتصال: {result}"
)
ADMIN_PANEL_ADDED_UNTESTED = (
    "⚠️ پنل ثبت شد: <code>{id}</code>\n\n"
    "اما اتصال برقرار نشد: {error}\n\n"
    "نشانی، نام کاربری و رمز را بررسی کنید. تا زمانی که اتصال برقرار نشود، "
    "اشتراک روی این پنل ساخته نمی‌شود."
)
ADMIN_PANEL_TEST_OK = "✅ اتصال برقرار است — {result}"
ADMIN_PANEL_TEST_FAILED = "❌ اتصال برقرار نشد:\n\n{error}"
ADMIN_PANEL_NO_KEY = (
    "<b>کلید رمزنگاری تنظیم نشده است</b>\n\n"
    "رمز پنل باید رمزنگاری‌شده ذخیره شود، پس تا زمانی که "
    "<code>MOONBOT_PANEL_KEY</code> در فایل تنظیمات سرور نباشد پنلی ثبت نمی‌شود.\n\n"
    "روی سرور اجرا کنید:\n"
    "<code>python3 -c \"import base64,os;print(base64.urlsafe_b64encode(os.urandom(32)).decode())\"</code>\n\n"
    "نتیجه را در <code>/etc/moongate-bot.env</code> با نام "
    "<code>MOONBOT_PANEL_KEY</code> بگذارید و سپس:\n"
    "<code>systemctl restart moongate-bot</code>"
)
ADMIN_PANEL_DELETED = "🗑 پنل حذف شد."
ADMIN_PANEL_CONFIRM_DELETE = (
    "پنل <b>{label}</b> حذف شود؟\n\n"
    "اشتراک‌هایی که پیش‌تر روی این پنل ساخته شده‌اند حذف نمی‌شوند؛ فقط ربات "
    "دیگر روی آن اشتراک نمی‌سازد."
)
ADMIN_PANEL_PASSWORD_SAVED = "🔑 رمز تازه ذخیره شد."

# Sent to every admin when a paid order could not be delivered automatically.
ADMIN_DELIVERY_FAILED = (
    "⚠️ <b>تحویل خودکار انجام نشد</b>\n\n"
    "سفارش: {title}\n"
    "خریدار: <code>{buyer}</code>\n"
    "شناسه: <code>{memo}</code>\n\n"
    "علت: <code>{error}</code>\n\n"
    "پرداخت تأیید شده است؛ اشتراک باید دستی ارسال شود."
)
ADMIN_DELIVERY_FAILED_NO_PANEL = (
    "⚠️ <b>تحویل خودکار انجام نشد</b>\n\n"
    "سفارش: {title}\n"
    "خریدار: <code>{buyer}</code>\n"
    "شناسه: <code>{memo}</code>\n\n"
    "نه پنلی ثبت شده و نه محتوای تحویل روی محصول تنظیم شده است. پرداخت تأیید "
    "شده است؛ اشتراک باید دستی ارسال شود."
)


ADMIN_PRODUCTS_TITLE = "<b>محصولات</b>\n\nبرای ویرایش، روی محصول بزنید."
ADMIN_PRODUCT_DETAIL = (
    "<b>{title}</b>\n"
    "<code>{id}</code>\n\n"
    "نوع: {kind}\n"
    "قیمت: <b>{price}</b>\n"
    "مدت: {days} روز\n"
    "حجم: {traffic}\n"
    "اعتبار: {credits}\n"
    "پنل: {panel}\n"
    "موجودی: {stock}\n"
    "وضعیت: {state}\n"
    "محتوای تحویل: {payload}"
)
ADMIN_PANEL_AUTO = "<i>نخستین پنل فعال</i>"

ADMIN_STOCK_UNLIMITED = "نامحدود"
ADMIN_STATE_ON = "فعال ✅"
ADMIN_STATE_OFF = "غیرفعال ⛔"
ADMIN_PAYLOAD_EMPTY = "<i>خالی — تحویل دستی</i>"

ADMIN_BTN_ADD_PRODUCT = "➕ محصول تازه"
ADMIN_BTN_TOGGLE = "روشن/خاموش"
ADMIN_BTN_EDIT_PRICE = "قیمت"
ADMIN_BTN_EDIT_TITLE = "عنوان"
ADMIN_BTN_EDIT_DESC = "توضیح"
ADMIN_BTN_EDIT_PAYLOAD = "محتوای تحویل"
ADMIN_BTN_EDIT_STOCK = "موجودی"
ADMIN_BTN_EDIT_DAYS = "مدت (روز)"
ADMIN_BTN_EDIT_TRAFFIC = "حجم (گیگابایت)"
ADMIN_BTN_PICK_PANEL = "🖧 پنل تحویل"
ADMIN_BTN_DELETE = "🗑 حذف"
ADMIN_BTN_CONFIRM_DELETE = "بله، حذف کن"

ADMIN_ASK_DAYS = "مدت اعتبار را به روز بفرستید (مثلاً ۳۰):"
ADMIN_ASK_TRAFFIC = (
    "حجم اشتراک را به گیگابایت بفرستید (مثلاً ۵۰).\n\n"
    "برای حجم نامحدود <code>0</code> بفرستید."
)
ADMIN_PICK_PANEL = (
    "<b>پنل تحویل این محصول</b>\n\n"
    "اشتراک این محصول روی پنل انتخابی ساخته می‌شود. اگر «نخستین پنل فعال» را "
    "انتخاب کنید، هر پنلی که فعال باشد استفاده می‌شود."
)
ADMIN_PANEL_ANY = "نخستین پنل فعال"


ADMIN_NEW_PICK_KIND = "نوع محصول تازه را انتخاب کنید:"
ADMIN_NEW_ASK_TITLE = "عنوان فارسی محصول را بفرستید:"
ADMIN_NEW_ASK_TITLE_EN = "عنوان انگلیسی را بفرستید (برای ساخت شناسه). با - رد کنید:"
ADMIN_NEW_ASK_PRICE = "قیمت را به دلار بفرستید (مثلاً 4.99):"
ADMIN_NEW_ASK_DAYS = "مدت اعتبار به روز را بفرستید (۰ اگر مدت ندارد):"
ADMIN_NEW_ASK_CREDITS = "تعداد اعتبار هوش مصنوعی را بفرستید:"
ADMIN_NEW_ASK_DESC = "توضیح کوتاه را بفرستید. با - رد کنید:"
ADMIN_NEW_DONE = "✅ محصول ساخته شد: <code>{id}</code>"

ADMIN_ASK_PRICE = "قیمت تازه را به دلار بفرستید (مثلاً 4.99):"
ADMIN_ASK_TITLE = "عنوان تازه را بفرستید:"
ADMIN_ASK_DESC = "توضیح تازه را بفرستید:"
ADMIN_ASK_PAYLOAD = (
    "محتوای تحویل را بفرستید — همان متنی که پس از پرداخت برای خریدار ارسال می‌شود "
    "(لینک اشتراک، کانفیگ و…). با - خالی کنید تا تحویل دستی شود:"
)
ADMIN_ASK_STOCK = "موجودی را بفرستید. برای نامحدود <code>-1</code> بفرستید:"
ADMIN_BAD_NUMBER = "عدد معتبر نیست. دوباره بفرستید."
ADMIN_SAVED = "✅ ذخیره شد."
ADMIN_DELETED = "🗑 حذف شد."

ADMIN_ORDERS_EMPTY = "سفارشی در انتظار بررسی نیست."
ADMIN_ORDER_DETAIL = (
    "<b>سفارش در انتظار بررسی</b>\n\n"
    "محصول: {title}\n"
    "مبلغ: <b>{price}</b>\n"
    "روش: {method}\n"
    "خریدار: {buyer}\n"
    "شناسه: <code>{memo}</code>\n"
    "{extra}"
    "تاریخ: {date}"
)
ADMIN_ORDER_CARD = "چهار رقم آخر کارت: <code>{last4}</code>\n"
ADMIN_ORDER_REFERENCE = "شماره پیگیری: <code>{reference}</code>\n"
ADMIN_ORDER_EMAIL = "ایمیل MoonGate: <code>{email}</code>\n"
ADMIN_BTN_APPROVE = "✅ تأیید"
ADMIN_BTN_REJECT = "❌ رد"
ADMIN_APPROVED = "تأیید شد و به خریدار اطلاع داده شد."
ADMIN_REJECTED = "رد شد و به خریدار اطلاع داده شد."
ADMIN_ORDER_GONE = "این سفارش دیگر در انتظار بررسی نیست."

BUYER_REJECTED = (
    "❌ پرداخت شما تأیید نشد.\n\n"
    "سفارش: {title}\nشناسه: <code>{memo}</code>\n\n"
    "اگر مبلغ را واریز کرده‌اید با پشتیبانی تماس بگیرید."
)

ADMIN_USERS_TITLE = "<b>کاربران</b> — صفحه {page}"
ADMIN_USER_LINE = "{icon} <code>{id}</code> {name} — {credits} اعتبار — {orders} سفارش"
ADMIN_USER_DETAIL = (
    "<b>کاربر</b>\n\n"
    "شناسه: <code>{id}</code>\n"
    "نام کاربری: {username}\n"
    "نقش: <b>{role}</b>\n"
    "وضعیت: {state}\n"
    "ایمیل MoonGate: {email}\n"
    "اعتبار: <b>{credits}</b>\n"
    "سفارش‌ها: {orders}\n"
    "عضویت: {created}\n"
    "آخرین فعالیت: {seen}"
)
ADMIN_USER_ACTIVE = "فعال ✅"
ADMIN_USER_BLOCKED = "مسدود ⛔"
ADMIN_BTN_BLOCK = "⛔ مسدود کن"
ADMIN_BTN_UNBLOCK = "✅ رفع مسدودی"
ADMIN_BTN_PROMOTE = "⬆️ مدیر کن"
ADMIN_BTN_DEMOTE = "⬇️ سلب مدیریت"
ADMIN_BTN_ADD_CREDITS = "➕ اعتبار"
ADMIN_BTN_MESSAGE_USER = "✉️ پیام"
ADMIN_ASK_CREDITS = "چند اعتبار اضافه شود؟ (عدد منفی برای کسر)"
ADMIN_ASK_USER_MESSAGE = "متن پیام برای این کاربر را بفرستید:"
ADMIN_MESSAGE_SENT = "✉️ پیام ارسال شد."
ADMIN_MESSAGE_FAILED = "ارسال ممکن نشد؛ کاربر ربات را بسته است."
ADMIN_SELF_PROTECT = "روی حساب خودتان این کار ممکن نیست."
ADMIN_OWNER_PROTECT = "این حساب مدیر اصلی است و تغییر نمی‌کند."
ADMIN_USER_NOT_FOUND = "کاربری با این شناسه پیدا نشد."
ADMIN_FIND_USER = "شناسه عددی یا نام کاربری را بفرستید:"

ADMIN_METHODS_TITLE = (
    "<b>روش‌های پرداخت</b>\n\n"
    "روش بدون نشانی برای خریدار نمایش داده نمی‌شود."
)
ADMIN_METHOD_DETAIL = (
    "<b>{label}</b>\n"
    "<code>{id}</code>\n\n"
    "نوع تسویه: {kind}\n"
    "شبکه: {network}\n"
    "نشانی: {address}\n"
    "وضعیت: {state}\n\n"
    "راهنمای خریدار:\n{instructions}"
)
ADMIN_METHOD_AUTO = "خودکار (زنجیره بررسی می‌شود)"
ADMIN_METHOD_MANUAL = "دستی (تأیید مدیر)"
ADMIN_METHOD_STARS = "Telegram Stars"
ADMIN_METHOD_NO_ADDRESS = "<i>ثبت نشده</i>"
ADMIN_BTN_EDIT_ADDRESS = "نشانی/شماره کارت"
ADMIN_BTN_EDIT_INSTRUCTIONS = "راهنمای خریدار"
ADMIN_ASK_ADDRESS = (
    "نشانی کیف پول یا شماره کارت را بفرستید.\n\n"
    "برای کارت به کارت، شماره کارت و نام صاحب حساب را در یک پیام بفرستید."
)
ADMIN_ASK_INSTRUCTIONS = "متن راهنما برای خریدار را بفرستید:"
ADMIN_METHOD_NEEDS_ADDRESS = (
    "برای فعال کردن این روش ابتدا نشانی یا شماره کارت را ثبت کنید."
)

ADMIN_ASK_BROADCAST = (
    "متن پیام همگانی را بفرستید. برای همه کاربران غیرمسدود ارسال می‌شود."
)
ADMIN_BROADCAST_CONFIRM = "پیام برای <b>{count}</b> کاربر ارسال شود؟"
ADMIN_BTN_BROADCAST_SEND = "ارسال کن"
ADMIN_BROADCAST_DONE = "📣 ارسال شد: {sent} موفق، {failed} ناموفق."

ADMIN_STATS = (
    "<b>آمار</b>\n\n"
    "کل کاربران: <b>{users}</b>\n"
    "کاربران فعال (۷ روز): <b>{active}</b>\n"
    "مسدود: <b>{blocked}</b>\n\n"
    "کل سفارش‌ها: <b>{orders}</b>\n"
    "تحویل‌شده: <b>{delivered}</b>\n"
    "در انتظار بررسی: <b>{review}</b>\n"
    "در انتظار پرداخت: <b>{pending}</b>\n\n"
    "درآمد تأییدشده: <b>{revenue}</b>\n"
    "درآمد ۳۰ روز اخیر: <b>{revenue30}</b>\n\n"
    "اعتبار هوش مصنوعی فروخته‌شده: <b>{credits}</b>\n"
    "توکن مصرف‌شده: <b>{tokens}</b>"
)

# ---------------------------------------------------------------- generic

CANCELLED = "لغو شد."
UNKNOWN = "دستور شناخته نشد. از دکمه‌های زیر استفاده کنید."
ERROR = "خطایی رخ داد. کمی بعد دوباره تلاش کنید."
SUPPORT_LINE = "\n\nپشتیبانی: {contact}"
STALE_BUTTON = "این دکمه دیگر معتبر نیست. از منو دوباره شروع کنید."
