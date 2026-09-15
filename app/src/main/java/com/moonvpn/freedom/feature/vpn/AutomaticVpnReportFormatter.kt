package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.localization.localText
import java.util.Locale

object AutomaticVpnReportFormatter {
    fun format(report: AutomaticConfigReport): String = buildString {
        append(localText("مقایسه روش‌های Inbound", "Inbound-method comparison")).append("\n")
        report.results.forEachIndexed { index, result ->
            appendResult(index, result)
            if (index != report.results.lastIndex) append("\n\n")
        }
        if (report.tuningResults.isNotEmpty()) {
            append("\n\n").append(localText("آزمایش تنظیمات گزینه برتر", "Winner tuning trials"))
                .append("\n")
            report.tuningResults.forEachIndexed { index, result ->
                appendResult(index, result)
                if (index != report.tuningResults.lastIndex) append("\n\n")
            }
        }
        report.selected?.let {
            append("\n\n⭐ ").append(localText("انتخاب و متصل شد", "Selected and connected"))
                .append(": ").append(it.candidate.label).append(" — ")
                .append(it.candidate.tuning.title)
            append("\n").append(localText("مسیر", "Route")).append(": ")
                .append(when (report.route) {
                    VpnRouteKind.DIRECT -> localText("مستقیم", "Direct")
                    VpnRouteKind.RELAY -> "Relay"
                    VpnRouteKind.UNKNOWN -> localText("نامشخص؛ تغییر سرور انجام نشد", "Unknown; server tuning skipped")
                })
        }
        if (report.serverTuningNotes.isNotEmpty()) {
            append("\n\n").append(localText("نتیجه BBR/FQ", "BBR/FQ result")).append(":\n")
            append(report.serverTuningNotes.joinToString("\n"))
        }
    }

    private fun StringBuilder.appendResult(index: Int, result: AutomaticConfigResult) {
            append(index + 1).append(". ").append(result.candidate.label)
            val method = runCatching { XrayTransportInspector.inspect(result.candidate).signature }
                .getOrNull()
            method?.let { append(" [").append(it).append("]") }
            append(" — ").append(result.candidate.tuning.title)
            if (result.score != null) append(" — ").append(number(result.score)).append("/100")
            result.benchmark?.let { benchmark ->
                append("\n")
                append(localText("دانلود", "Download")).append(": ")
                    .append(number((benchmark.averageDownloadKbps ?: 0.0) / 1000.0)).append(" Mbps")
                append(" | ").append(localText("آپلود", "Upload")).append(": ")
                    .append(number((benchmark.averageUploadKbps ?: 0.0) / 1000.0)).append(" Mbps")
                append("\nPing: ").append(number(benchmark.averageLatencyMs ?: 0.0)).append(" ms")
                append(" | Jitter: ").append(number(benchmark.averageJitterMs ?: 0.0)).append(" ms")
                append(" | Loss: ").append(number(benchmark.averagePacketLossPercent ?: 0.0)).append("%")
            }
            result.error?.let { append("\n").append(it) }
    }

    private fun number(value: Double) = String.format(Locale.US, "%.1f", value)
}
