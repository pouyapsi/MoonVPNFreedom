package com.moonvpn.freedom.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.localization.localText

@Composable
internal fun TelegramBackupFields(
    chatId: String,
    token: String,
    onChatIdChange: (String) -> Unit,
    onTokenChange: (String) -> Unit
) {
    Text(
        localText(
            "بکاپ خودکار تلگرام (اختیاری)",
            "Automatic Telegram backup (optional)",
            "Автоматическая резервная копия в Telegram (необязательно)",
            "Telegram 自动备份（可选）"
        ),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 8.dp)
    )
    Text(
        localText(
            "هر دو گزینه اختیاری‌اند و ذخیره سرور به آن‌ها وابسته نیست. فقط اگر هر دو مقدار را وارد کنید، ارسال بکاپ تلگرام فعال می‌شود. توکن به‌صورت رمزگذاری‌شده روی گوشی ذخیره می‌شود.",
            "Both fields are optional and never block saving the server. Telegram backups are enabled only when both are provided. The token is encrypted on this device.",
            "Если указаны оба значения, панель сможет отправлять резервные копии в этот Chat ID. Токен хранится на устройстве в зашифрованном виде.",
            "同时提供这两个值后，面板即可将备份文件发送到此 Chat ID。令牌会加密保存在本设备上。"
        ),
        style = MaterialTheme.typography.bodySmall
    )
    SetupField(
        chatId,
        { onChatIdChange(it.filter { character -> character.isDigit() || character == '-' }) },
        "Telegram Chat ID",
        "Example: 123456789",
        numeric = true
    )
    SetupField(
        token,
        onTokenChange,
        "Backup Bot Token (optional)",
        "Example: 123456789:AAExampleToken",
        password = true
    )
}
