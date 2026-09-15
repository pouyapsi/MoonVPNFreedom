package com.moonvpn.freedom.feature.plus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.feature.vpn.InternalVpnController
import com.moonvpn.freedom.feature.vpn.VpnRuntimeState
import com.moonvpn.freedom.localization.localText

@Composable
internal fun SmartVpnLauncherCard(plus: Boolean, onOpen: () -> Unit) {
    val runtime by InternalVpnController.state.collectAsState()
    val connected = runtime as? VpnRuntimeState.Connected
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                localText("VPN هوشمند گوشی", "Smart device VPN"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                if (connected != null) {
                    localText("متصل: ${connected.label}", "Connected: ${connected.label}")
                } else {
                    localText(
                        "بهترین روش ذخیره‌شده را انتخاب می‌کند و تمام اینترنت گوشی را از تونل عبور می‌دهد.",
                        "Selects the best saved method and routes the device through the tunnel."
                    )
                }
            )
            Button(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
                Text(
                    localText(
                        if (plus) "بازکردن VPN" else "VPN هوشمند (Plus)",
                        if (plus) "Open VPN" else "Smart VPN (Plus)"
                    )
                )
            }
        }
    }
}
