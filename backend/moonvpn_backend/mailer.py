"""
Outgoing mail for MoonGate.

Only the standard library is used (`smtplib`, `email.message`), so the backend
gains no new dependency. Configuration is read from the environment at call time
rather than at import time, so a running service picks up a corrected setting
after a restart without the module failing to import when mail is not configured
yet.

Delivery is best-effort from the caller's point of view: `send_verification_code`
raises `MailNotConfigured` or `MailSendFailed`, and the endpoints translate those
into a 503 so a registration is never silently lost.
"""
from __future__ import annotations

import os
import smtplib
import ssl
from email.message import EmailMessage
from email.utils import formataddr, make_msgid


class MailNotConfigured(RuntimeError):
    """Raised when SMTP settings are missing or incomplete."""


class MailSendFailed(RuntimeError):
    """Raised when the SMTP conversation failed."""


DEFAULT_SENDER_NAME = "MoonGate"
# Codes are short-lived; the copy states the window so it matches the backend.
CODE_TTL_MINUTES = 10


def _setting(name: str, default: str = "") -> str:
    return os.getenv(name, default).strip()


def smtp_configured() -> bool:
    """True when enough is set to attempt a send."""
    return bool(_setting("MOONGATE_SMTP_HOST") and _setting("MOONGATE_SMTP_FROM"))


def _connect() -> smtplib.SMTP | smtplib.SMTP_SSL:
    host = _setting("MOONGATE_SMTP_HOST")
    port = int(_setting("MOONGATE_SMTP_PORT", "587") or "587")
    timeout = int(_setting("MOONGATE_SMTP_TIMEOUT", "20") or "20")
    use_ssl = _setting("MOONGATE_SMTP_SSL", "false").lower() == "true"
    use_starttls = _setting("MOONGATE_SMTP_STARTTLS", "true").lower() == "true"

    context = ssl.create_default_context()
    if use_ssl:
        return smtplib.SMTP_SSL(host, port, timeout=timeout, context=context)

    client = smtplib.SMTP(host, port, timeout=timeout)
    if use_starttls:
        client.starttls(context=context)
    return client


def _send(to_address: str, subject: str, body: str) -> None:
    if not smtp_configured():
        raise MailNotConfigured(
            "Set MOONGATE_SMTP_HOST and MOONGATE_SMTP_FROM to send mail."
        )

    sender = _setting("MOONGATE_SMTP_FROM")
    sender_name = _setting("MOONGATE_SMTP_FROM_NAME", DEFAULT_SENDER_NAME)
    username = _setting("MOONGATE_SMTP_USER")
    password = os.getenv("MOONGATE_SMTP_PASSWORD", "")

    message = EmailMessage()
    message["From"] = formataddr((sender_name, sender))
    message["To"] = to_address
    message["Subject"] = subject
    message["Message-ID"] = make_msgid(domain=sender.rsplit("@", 1)[-1])
    message["Auto-Submitted"] = "auto-generated"
    message.set_content(body)

    try:
        with _connect() as client:
            if username and password:
                client.login(username, password)
            client.send_message(message)
    except (smtplib.SMTPException, OSError, ssl.SSLError) as error:
        # The exception text can name the relay and the recipient; keep it in the
        # service log and let the caller return a generic 503 to the client.
        raise MailSendFailed(str(error)) from error


def send_verification_code(to_address: str, code: str) -> None:
    """Sends a bilingual account-verification code."""
    subject = "MoonGate — کد تأیید حساب / Account verification code"
    body = (
        "MoonGate\n"
        "\n"
        f"کد تأیید حساب شما: {code}\n"
        f"این کد {CODE_TTL_MINUTES} دقیقه اعتبار دارد.\n"
        "اگر شما درخواست ساخت حساب نداده‌اید، این پیام را نادیده بگیرید.\n"
        "\n"
        "----\n"
        "\n"
        f"Your account verification code: {code}\n"
        f"The code is valid for {CODE_TTL_MINUTES} minutes.\n"
        "If you did not request an account, ignore this message.\n"
        "\n"
        "MoonGate never asks for your server password, private key or bot token.\n"
    )
    _send(to_address, subject, body)


def send_order_reviewed(to_address: str, approved: bool, note: str = "") -> None:
    """Tells the buyer that an admin approved or rejected a manual payment."""
    if approved:
        subject = "MoonGate — پرداخت تأیید شد / Payment approved"
        body = (
            "MoonGate\n"
            "\n"
            "پرداخت شما تأیید شد و طرح Plus روی حساب شما فعال است.\n"
            "\n"
            "----\n"
            "\n"
            "Your payment was approved and Plus is now active on your account.\n"
        )
    else:
        subject = "MoonGate — پرداخت تأیید نشد / Payment not approved"
        body = (
            "MoonGate\n"
            "\n"
            "پرداخت شما تأیید نشد.\n"
            "\n"
            "----\n"
            "\n"
            "Your payment was not approved.\n"
        )

    if note.strip():
        body += f"\n{note.strip()}\n"

    _send(to_address, subject, body)
