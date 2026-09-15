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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.localization.localText
import java.util.Locale

@Composable
internal fun VpnResultSection(title: String, results: List<AutomaticConfigResult>) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        results.forEachIndexed { index, result -> VpnResultCard(index + 1, result) }
    }
}

@Composable
private fun VpnResultCard(index: Int, result: AutomaticConfigResult) {
    val stable = VpnPathStabilityPolicy.isStable(result.benchmark)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (stable) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "$index. ${result.candidate.label}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            val signature = runCatching {
                XrayTransportInspector.inspect(result.candidate).signature
            }.getOrNull().orEmpty()
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    listOf(signature, result.candidate.tuning.title)
                        .filter(String::isNotBlank).joinToString("  •  "),
                    style = MaterialTheme.typography.bodyMedium
                )
                result.benchmark?.let { benchmark ->
                    Text(
                        "↓ ${metric((benchmark.averageDownloadKbps ?: 0.0) / 1000.0)}  " +
                            "↑ ${metric((benchmark.averageUploadKbps ?: 0.0) / 1000.0)} Mbps",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Ping ${metric(benchmark.averageLatencyMs ?: 0.0)} ms  •  " +
                            "Jitter ${metric(benchmark.averageJitterMs ?: 0.0)} ms  •  " +
                            "Loss ${metric(benchmark.averagePacketLossPercent ?: 0.0)}%",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                result.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            if (stable) {
                Text(
                    localText("پایدار", "Stable"),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun metric(value: Double): String = String.format(Locale.US, "%.1f", value)
