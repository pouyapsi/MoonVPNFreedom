package com.moonvpn.freedom.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.security.SavedUserIdentity
import com.moonvpn.freedom.localization.localText

@Composable
internal fun UserIdentityFields(
    email: String,
    telegramUserId: String,
    saved: SavedUserIdentity,
    accountEmail: String,
    onEmailChange: (String) -> Unit,
    onTelegramUserIdChange: (String) -> Unit
) {
    Text(
        localText("اطلاعات قابل استفاده برای سرورهای بعدی", "Reusable user details"),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 8.dp)
    )
    Text(
        localText(
            "ایمیل و شناسهٔ عددی تلگرام به‌صورت رمزگذاری‌شده روی گوشی ذخیره می‌شوند و هنگام افزودن سرور دیگر پیشنهاد خواهند شد.",
            "The email and numeric Telegram user ID are encrypted on this device and suggested when another server is added."
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    SetupField(email, onEmailChange, "Email for SSL", "Example: owner@example.com", email = true)
    SetupField(
        telegramUserId,
        { onTelegramUserIdChange(it.filter(Char::isDigit)) },
        "Telegram numeric user ID",
        "Example: 123456789",
        numeric = true
    )
    if (saved.email.isNotBlank() || saved.telegramUserId.isNotBlank()) {
        val differs = saved.email != email || saved.telegramUserId != telegramUserId
        if (differs) {
            OutlinedButton(
                onClick = {
                    if (saved.email.isNotBlank()) onEmailChange(saved.email)
                    if (saved.telegramUserId.isNotBlank()) onTelegramUserIdChange(saved.telegramUserId)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(localText("استفاده از اطلاعات کاربر ذخیره‌شده", "Use saved user details"))
            }
        }
    }
    if (accountEmail.isNotBlank() && accountEmail != email && accountEmail != saved.email) {
        OutlinedButton(onClick = { onEmailChange(accountEmail) }, modifier = Modifier.fillMaxWidth()) {
            Text(localText("استفاده از ایمیل حساب: $accountEmail", "Use account email: $accountEmail"))
        }
    }
}
