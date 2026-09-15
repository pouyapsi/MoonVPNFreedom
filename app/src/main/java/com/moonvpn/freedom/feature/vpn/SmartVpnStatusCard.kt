package com.moonvpn.freedom.feature.vpn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.localization.localText

@Composable
internal fun SmartVpnStatusCard(runtime: VpnRuntimeState, report: AutomaticConfigReport?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val connected = runtime as? VpnRuntimeState.Connected
            Text(
                if (connected == null) localText("آمادهٔ اتصال", "Ready to connect")
                else localText("متصل", "Connected"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            connected?.let { Text(it.label, fontWeight = FontWeight.SemiBold) }
            report?.selected?.let { Text(it.candidate.tuning.title) }
            Text(localText(
                "تمام ترافیک گوشی از VPN عبور می‌کند؛ تنظیمات سرور در این بخش تغییر نمی‌کند.",
                "All device traffic uses the VPN; this screen never changes server settings."
            ))
        }
    }
}
