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

@Composable
internal fun VpnSelectionSummary(report: AutomaticConfigReport) {
    val selected = report.selected ?: return
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                localText("⭐ متصل شد", "⭐ Connected"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(selected.candidate.label, fontWeight = FontWeight.SemiBold)
                Text(selected.candidate.tuning.title)
            }
            Text(
                localText("مسیر: ${routeTitle(report.route)}", "Route: ${routeTitle(report.route)}"),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
    if (report.serverTuningNotes.isNotEmpty()) {
        val retainedHealthySettings = report.serverTuningNotes.any {
            it.contains("Existing TCP/queue settings were retained", ignoreCase = true)
        } && report.serverTuningNotes.any {
            it.contains("Final TCP: bbr", ignoreCase = true)
        }
        Text(
            if (retainedHealthySettings) {
                localText("بهینه‌سازی سرور تکمیل شد", "Server optimization completed")
            } else {
                localText("نتیجه تنظیم شبکه سرور", "Server network result")
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (retainedHealthySettings) {
                    Text(
                        localText(
                            "سرور از قبل روی BBR و FQ تنظیم بوده است. آزمایش‌ها بهبود پایدار دیگری را ثابت نکردند؛ بنابراین تنظیم سالم فعلی عمداً حفظ شد و عملیات نیمه‌تمام نیست.",
                            "The server was already using BBR and FQ. Tests did not prove a safer stable improvement, so the healthy settings were deliberately retained; the operation is complete."
                        ),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    report.serverTuningNotes.forEach { note ->
                        note.lineSequence().filter(String::isNotBlank).forEach { Text(it) }
                    }
                }
            }
        }
    }
}

private fun routeTitle(route: VpnRouteKind): String = when (route) {
    VpnRouteKind.DIRECT -> localText("مستقیم", "Direct")
    VpnRouteKind.RELAY -> "Relay"
    VpnRouteKind.UNKNOWN -> localText("نامشخص", "Unknown")
}
