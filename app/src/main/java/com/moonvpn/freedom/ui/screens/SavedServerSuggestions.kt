package com.moonvpn.freedom.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.localization.localText

@Composable
internal fun SavedServerSuggestions(
    servers: List<ServerInfo>,
    onSelect: (ServerInfo) -> Unit
) {
    if (servers.isEmpty()) return
    Text(
        localText("سرورهای ذخیره‌شده", "Saved servers", "Сохранённые серверы", "已保存的服务器"),
        style = MaterialTheme.typography.titleMedium
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(servers, key = { it.id.ifBlank { it.ip } }) { server ->
            OutlinedButton(
                onClick = { onSelect(server) },
                modifier = Modifier.widthIn(min = 150.dp, max = 230.dp)
            ) {
                Column(horizontalAlignment = Alignment.Start) {
                    Text(
                        server.name.ifBlank { server.ip },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        server.ip,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
