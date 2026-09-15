package com.moonvpn.freedom.feature.vpn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.localization.localText

@Composable
internal fun AutomaticVpnReportView(report: AutomaticConfigReport) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        VpnResultSection(
            title = localText("مقایسه روش‌های اتصال", "Connection-method comparison"),
            results = report.results
        )
        if (report.tuningResults.isNotEmpty()) {
            VpnResultSection(
                title = localText("تنظیمات روش برتر", "Winner profile tuning"),
                results = report.tuningResults
            )
        }
        VpnSelectionSummary(report)
    }
}
