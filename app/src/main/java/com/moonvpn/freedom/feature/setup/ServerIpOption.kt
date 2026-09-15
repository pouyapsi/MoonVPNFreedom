package com.moonvpn.freedom.feature.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.moonvpn.freedom.localization.localText

@Composable
fun ServerIpOption(checked: Boolean, serverIp: String, onCheckedChange: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(localText(
                "استفاده از IP سرور به‌جای دامنه",
                "Use server IP instead of a domain",
                "Использовать IP сервера вместо домена",
                "使用服务器 IP 而非域名"
            )) },
            leadingContent = { Checkbox(checked, onCheckedChange) }
        )
        if (checked) Text(
            localText(
                "آدرس پنل: ${serverIp.ifBlank { "IP سرور" }} — IPv4 عمومی لازم است. برای صدور و تمدید خودکار HTTPS، پورت ۸۰ باید از اینترنت باز باشد.",
                "Panel address: ${serverIp.ifBlank { "server IP" }}. A public IPv4 is required. Keep port 80 reachable for HTTPS issuance and automatic renewal.",
                "Адрес панели: $serverIp. Нужен публичный IPv4 и открытый порт 80 для выпуска и продления HTTPS.",
                "面板地址：$serverIp。需要公网 IPv4，保持端口 80 可访问以签发和自动续期 HTTPS 证书。"
            ), style = MaterialTheme.typography.bodySmall
        )
    }
}
