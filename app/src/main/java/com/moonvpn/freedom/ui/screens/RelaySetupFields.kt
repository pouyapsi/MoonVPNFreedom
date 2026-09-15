package com.moonvpn.freedom.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.moonvpn.freedom.localization.localText

@Composable
internal fun RelaySetupFields(
    enabled: Boolean,
    ip: String,
    username: String,
    password: String,
    port: String,
    onEnabledChange: (Boolean) -> Unit,
    onIpChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPortChange: (String) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = enabled, onCheckedChange = onEnabledChange)
        Text(localText("استفاده از سرور Relay", "Use a Relay server", "Использовать Relay", "使用中继服务器"))
    }
    if (!enabled) return
    Text(
        localText("اطلاعات Relay", "Relay details", "Данные Relay", "中继信息"),
        style = MaterialTheme.typography.titleMedium
    )
    SetupField(ip, onIpChange, "Relay IP / Host", "Example: 198.51.100.20")
    SetupField(username, onUsernameChange, "Relay SSH username", "Example: root")
    SetupField(
        password,
        onPasswordChange,
        "Relay SSH password",
        "Example: StrongRelayPassword!",
        password = true
    )
    SetupField(
        port,
        { onPortChange(it.filter(Char::isDigit)) },
        "Relay SSH port",
        "Example: 22",
        numeric = true
    )
}
